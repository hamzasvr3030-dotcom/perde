package kopru.sync

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Köprü bulut eşitlemesi (ortak dosya: _ortak/kopru/Kopru.kt — bütün uygulamalarda aynı).
 *
 * Uygulama her tablo için bir [Table] verir:
 *  - local(): sunucuya gidebilecek satırlar (id, updated ms ve tablo alanları; gizli/özel olanlar hiç verilmez)
 *  - apply(rows): sunucudan gelen satırları uygular — "son düzenlenen kazanır"; deleted=1 ise yerelde siler.
 *    Gizli/özel yerel kayıtlara asla dokunmaz. Ana iş parçacığında çağrılır.
 *
 * Silme: sunucuya gönderilmiş ama artık local()'da olmayan id'ler "deleted" işaretiyle gider
 * (toplu kayıp ihtimaline karşı tek seferde çok sayıda silme yapılmaz).
 * İnternet yoksa sessizce atlanır; uygulama çevrimdışı çalışmaya devam eder.
 */
interface Table {
    /** "iz/entries" gibi: /api/<uygulama>/<tablo> */
    val path: String
    /** Yalnızca gönderilir, sunucudan çekilmez (ör. Seyir günlük özetleri). */
    val pushOnly: Boolean get() = false
    /** Yalnızca çekilir (yerelde değiştirilen satırlar da gönderilir; silme gönderilmez). */
    val pullOnly: Boolean get() = false
    /** Yerelde kaybolan satırlar sunucuda silinsin mi (günlük/geçmiş kayıtlarında false: eskiler telefondan düşse de sunucuda kalır). */
    val sendDeletes: Boolean get() = !pullOnly
    /** false ise bu tur atlanır (ör. İz'de sahte günlük açıkken ya da veri okunamadıysa). */
    fun active(): Boolean = true
    suspend fun local(): List<JSONObject>
    suspend fun apply(rows: List<JSONObject>)
}

object Kopru {
    const val DEFAULT_URL = "https://kopru.hamzasvr3030.workers.dev"
    private const val ALIAS = "kopru_token_key"
    private const val MAX_MASS_DELETE = 10

    private lateinit var sp: SharedPreferences
    private var tables: () -> List<Table> = { emptyList() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private val lock = kotlinx.coroutines.sync.Mutex()

    var enabled by mutableStateOf(false); private set
    var url by mutableStateOf(DEFAULT_URL); private set
    var hasToken by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set
    /** Her başarılı eşitlemede artar (ekranlar yenilenebilsin). */
    var version by mutableIntStateOf(0); private set

    fun init(ctx: Context, tables: () -> List<Table>) {
        sp = ctx.applicationContext.getSharedPreferences("kopru", Context.MODE_PRIVATE)
        this.tables = tables
        enabled = sp.getBoolean("enabled", false)
        url = sp.getString("url", DEFAULT_URL) ?: DEFAULT_URL
        hasToken = !sp.getString("token", null).isNullOrEmpty()
        status = sp.getString("status", "") ?: ""
    }

    private fun ready() = ::sp.isInitialized && enabled && hasToken

    /** Değişiklikten sonra çağrılır: birkaç saniye içinde (art arda değişiklikler birleşerek) eşitler. */
    /** Sunucudan gelen satırlar uygulanırken true: uygulamanın kendi kaydı yeni bir eşitleme tetiklemesin. */
    @Volatile private var applying = false

    fun poke(ctx: Context, delayMs: Long = 4000) {
        if (!ready() || applying) return
        val app = ctx.applicationContext
        pending?.cancel()
        // Yalnızca bekleme iptal edilebilir; eşitlemenin kendisi ayrı bir işte çalışır,
        // sonraki poke onu yarıda kesemez (aksi hâlde imleç kaydedilmeden iş ölür ve döngüye girer).
        pending = scope.launch { delay(delayMs); scope.launch { runCatching { sync(app) } } }
    }

    /** Elle "Şimdi eşitle". Sonucu metin olarak döndürür. */
    suspend fun syncNow(ctx: Context): String = withContext(Dispatchers.IO) { sync(ctx.applicationContext) }

    // ---------------------------------------------------------------- eşitleme
    private suspend fun sync(ctx: Context): String = lock.withLock {
        if (!ready()) return@withLock "Eşitleme kapalı"
        val token = token() ?: return@withLock setStatus("Token okunamadı; yeniden gir")
        withContext(Dispatchers.Main) { busy = true }
        try {
            var pulled = 0; var pushed = 0; var deleted = 0; var held = 0
            for (t in tables()) {
                if (!withContext(Dispatchers.Main) { t.active() }) continue
                val key = t.path.replace('/', '_')
                // 1) çek
                if (!t.pushOnly) {
                    var cursor = sp.getString("cur_$key", "0") ?: "0"
                    var guard = 0
                    while (guard++ < 50) {
                        val r = http("GET", "/api/${t.path}?since=${java.net.URLEncoder.encode(cursor, "UTF-8")}&limit=500", token, null)
                        val arr = r.optJSONArray("rows") ?: JSONArray()
                        val rows = (0 until arr.length()).map { arr.getJSONObject(it) }
                        if (rows.isNotEmpty()) {
                            withContext(Dispatchers.Main) { applying = true; try { t.apply(rows) } finally { applying = false } }
                            val known = known(key)
                            rows.forEach { if (it.optInt("deleted") == 1) known.remove(it.getString("id")) else known.add(it.getString("id")) }
                            saveKnown(key, known)
                            pulled += rows.size
                        }
                        cursor = r.optString("next", cursor)
                        sp.edit().putString("cur_$key", cursor).apply()
                        if (!r.optBoolean("more")) break
                    }
                }
                // 2) gönder: işaretten sonra değişenler + kaybolanlar (silme)
                val local = withContext(Dispatchers.Main) { t.local() }
                val mark = sp.getLong("mark_$key", 0)
                val changed = local.filter { it.optLong("updated") > mark }
                val known = known(key)
                val ids = local.mapTo(HashSet()) { it.getString("id") }
                var gone = if (!t.sendDeletes) emptyList() else known.filter { it !in ids }
                if (gone.size > MAX_MASS_DELETE && gone.size * 2 > known.size) { held += gone.size; gone = emptyList() }
                val now = System.currentTimeMillis()
                val out = changed + gone.map { JSONObject().put("id", it).put("updated", now).put("deleted", 1) }
                out.chunked(400).forEach { chunk -> http("POST", "/api/${t.path}", token, JSONObject().put("rows", JSONArray(chunk))) }
                if (out.isNotEmpty()) {
                    known.addAll(changed.map { it.getString("id") }); known.removeAll(gone.toSet()); saveKnown(key, known)
                    sp.edit().putLong("mark_$key", maxOf(mark, changed.maxOfOrNull { it.optLong("updated") } ?: mark)).apply()
                }
                pushed += changed.size; deleted += gone.size
            }
            withContext(Dispatchers.Main) { version++ }
            val time = SimpleDateFormat("d MMM HH:mm", Locale("tr")).format(Date())
            val parts = listOfNotNull(
                "$time eşitlendi", if (pulled > 0) "$pulled geldi" else null, if (pushed > 0) "$pushed gitti" else null,
                if (deleted > 0) "$deleted silindi" else null,
                if (held > 0) "⚠ $held silme bekletildi (çok sayıda kayıp; yerel veri sıfırlanmış olabilir)" else null,
            )
            sp.edit().putLong("lastOk", System.currentTimeMillis()).apply()
            report(ctx, token, null)
            return@withLock setStatus(parts.joinToString(" · "))
        } catch (e: Exception) {
            val msg = explain(e)
            report(ctx, token, msg)
            return@withLock setStatus(msg)
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { busy = false }
        }
    }

    private suspend fun setStatus(s: String): String { sp.edit().putString("status", s).apply(); withContext(NonCancellable + Dispatchers.Main) { status = s }; return s }

    private fun known(key: String): MutableSet<String> = HashSet(sp.getStringSet("known_$key", emptySet()) ?: emptySet())
    private fun saveKnown(key: String, s: Set<String>) { sp.edit().putStringSet("known_$key", HashSet(s)).apply() }

    private class AuthError : Exception()
    private class HttpError(val code: Int, val detail: String) : Exception("sunucu $code: $detail")

    /** Hatanın gerçek sebebi, kullanıcıya okunur biçimde. */
    fun explain(e: Throwable): String = when (e) {
        is AuthError -> "Token geçersiz (401) — Köprü ayarlarından yeniden gir"
        is HttpError -> when (e.code) {
            in 500..599 -> "Sunucu hatası (${e.code}); sonra yeniden denenecek"
            413 -> "İstek çok büyük (413)"
            else -> "Sunucu isteği reddetti (${e.code}): ${e.detail}"
        }
        is java.net.SocketTimeoutException -> "Zaman aşımı: sunucu yanıt vermedi; sonra yeniden denenecek"
        is java.net.UnknownHostException -> "Adres bulunamadı: internet yok ya da sunucu adresi yanlış"
        is java.net.ConnectException -> "Bağlantı kurulamadı (sunucu kapalı ya da ağ engelliyor)"
        is javax.net.ssl.SSLException -> "Güvenli bağlantı (SSL) hatası: ${e.message?.take(80) ?: ""}"
        is java.net.MalformedURLException -> "Sunucu adresi geçersiz — Köprü ayarlarından düzelt"
        is IOException -> "Ağ hatası: ${e.message?.take(100) ?: e.javaClass.simpleName}"
        is org.json.JSONException -> "Sunucu yanıtı okunamadı: ${e.message?.take(80) ?: ""}"
        else -> "Hata: ${e.message?.take(120) ?: e.javaClass.simpleName}"
    }

    /** Eşitleme sonucunu sunucuya bildirir (Claude'un durum aracında görünür). Ağ yoksa sessizce geçer. */
    private fun report(ctx: Context, token: String, error: String?) {
        val app = runCatching { tables().firstOrNull()?.path?.substringBefore('/') }.getOrNull() ?: return
        val ver = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
        runCatching { http("POST", "/api/status", token, JSONObject().put("app", app).put("ok", error == null).put("error", error ?: JSONObject.NULL).put("version", ver)) }
    }

    /** Arka plandan günde bir kez: son başarılı eşitleme 20 saatten eskiyse hemen eşitler. */
    fun daily(ctx: Context) {
        if (!ready()) return
        val now = System.currentTimeMillis()
        // saatte en fazla bir deneme (ağ yoksa pil tüketmesin)
        if (now - sp.getLong("lastOk", 0) > 20 * 3600_000L && now - sp.getLong("dailyTry", 0) > 3600_000L) {
            sp.edit().putLong("dailyTry", now).apply(); poke(ctx, 1000)
        }
    }

    private fun http(method: String, path: String, token: String, body: JSONObject?): JSONObject {
        val c = URL(url.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            if (code == 401) throw AuthError()
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw HttpError(code, runCatching { JSONObject(text).optString("error") }.getOrDefault(text.take(120)))
            return JSONObject(text.ifEmpty { "{}" })
        } finally { c.disconnect() }
    }

    // ---------------------------------------------------------------- ayarlar
    fun setEnabled(ctx: Context, on: Boolean) {
        enabled = on; sp.edit().putBoolean("enabled", on).apply()
        if (on) poke(ctx, 300)
    }

    fun setConfig(ctx: Context, newUrl: String, newToken: String?) {
        val u = newUrl.trim().trimEnd('/').ifEmpty { DEFAULT_URL }
        val changedServer = u != url
        url = u
        val e = sp.edit().putString("url", u)
        if (!newToken.isNullOrBlank()) e.putString("token", seal(newToken.trim()))
        if (changedServer) e.clearSync()
        e.apply()
        hasToken = !sp.getString("token", null).isNullOrEmpty()
        poke(ctx, 300)
    }

    /** Sunucu değişince imleçler ve bilinen id'ler sıfırlanır (her şey yeniden gönderilir). */
    private fun SharedPreferences.Editor.clearSync(): SharedPreferences.Editor {
        sp.all.keys.filter { it.startsWith("cur_") || it.startsWith("mark_") || it.startsWith("known_") }.forEach { remove(it) }
        return this
    }

    fun forget(ctx: Context) {
        sp.edit().remove("token").putBoolean("enabled", false).clearSync().apply()
        hasToken = false; enabled = false; status = ""
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    private fun seal(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    private fun token(): String? = runCatching {
        val b = Base64.decode(sp.getString("token", null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()

    // ---------------------------------------------------------------- yardımcılar (uygulama adaptörleri için)
    /** epochDay ↔ "YYYY-AA-GG" */
    fun dayStr(epochDay: Long): String = java.time.LocalDate.ofEpochDay(epochDay).toString()
    fun dayOf(s: String?): Long? = runCatching { java.time.LocalDate.parse(s).toEpochDay() }.getOrNull()
    fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else optString(k)
    fun JSONObject.isDeleted() = optInt("deleted") == 1
    fun JSONObject.upd() = optLong("updated")
    fun strings(json: String?): List<String> = runCatching { JSONArray(json ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
}

/**
 * Ayarlar ekranına konan kart: aç/kapat, sunucu adresi, token, şimdi eşitle, son durum.
 * [what]: bu uygulamadan neyin gittiğini anlatan kısa metin (gizlilik için açıkça yazılır).
 */
@Composable
fun KopruCard(what: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var edit by remember { mutableStateOf(!Kopru.hasToken) }
    var u by remember { mutableStateOf(Kopru.url) }
    var t by remember { mutableStateOf("") }
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Köprü · bulut eşitleme", fontWeight = FontWeight.SemiBold)
                    Text("Claude'la konuşurken eklenenler burada görünür; buradakiler Claude'a gider.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(Kopru.enabled, { on -> if (on && !Kopru.hasToken) edit = true; Kopru.setEnabled(ctx, on && Kopru.hasToken) }, enabled = Kopru.hasToken || Kopru.enabled)
            }
            Text(what, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (edit) {
                OutlinedTextField(u, { u = it }, label = { Text("Sunucu adresi") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(t, { t = it }, label = { Text("API token") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { clip.getText()?.text?.trim()?.let { t = it } }) { Text("Yapıştır") } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { Kopru.setConfig(ctx, u, t); Kopru.setEnabled(ctx, true); t = ""; edit = false }, enabled = t.isNotBlank() || (Kopru.hasToken && u != Kopru.url)) { Text("Kaydet ve aç") }
                    if (Kopru.hasToken) TextButton(onClick = { edit = false; u = Kopru.url; t = "" }) { Text("Vazgeç") }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { scope.launch { Kopru.syncNow(ctx) } }, enabled = Kopru.enabled && !Kopru.busy) {
                        if (Kopru.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Şimdi eşitle")
                    }
                    TextButton(onClick = { edit = true }) { Text("Ayarlar") }
                    TextButton(onClick = { Kopru.forget(ctx); edit = true }) { Text("Bağlantıyı kaldır") }
                }
            }
            if (Kopru.status.isNotEmpty()) Text(Kopru.status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
