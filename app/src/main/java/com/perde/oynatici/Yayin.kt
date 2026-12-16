package com.perde.oynatici

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kopru.sync.Kopru
import kopru.sync.Kopru.isDeleted
import kopru.sync.Kopru.str
import kopru.sync.Kopru.upd
import kopru.sync.Table
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Yayınlanan öğe. [key]: bu telefondaki dosya (yalnızca telefonda tutulur, sunucuya gitmez). */
data class YayinItem(
    val id: String, val baslik: String, val video: Boolean, val url: String, val kapak: String, val sure: Int, val kalinan: Int,
    val dosya: String, val boyut: Long, val cihaz: String, val created: Long, val updated: Long, val key: String = "",
)

/**
 * Telefon ↔ bilgisayar yayınları. Köprü'ye yalnızca bilgi kaydı gider (bağlantı, başlık, süre, kalınan saniye);
 * medya dosyası hiçbir zaman internete yüklenmez.
 */
object Yayin {
    val items = mutableStateListOf<YayinItem>()
    private var loaded = false
    private val main = Handler(Looper.getMainLooper())
    @Volatile var app: Context? = null

    fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val a = JSONArray(Prefs.sp.getString("kopru_yayin", "[]"))
            for (i in 0 until a.length()) a.getJSONObject(i).let { o -> items += from(o, o.optString("key")) }
        }
    }

    private fun save() {
        val a = JSONArray(); items.forEach { a.put(row(it).put("key", it.key)) }
        Prefs.sp.edit().putString("kopru_yayin", a.toString()).apply()
    }

    fun row(x: YayinItem): JSONObject = JSONObject().put("id", x.id).put("baslik", x.baslik).put("tur", if (x.video) "video" else "muzik")
        .put("kaynak_url", x.url).put("kapak_url", x.kapak).put("sure_sn", x.sure).put("kalinan_sn", x.kalinan).put("yerel_dosya_adi", x.dosya)
        .put("boyut", x.boyut).put("cihaz", x.cihaz).put("created", x.created).put("updated", x.updated).put("source", "kadraj")

    fun from(o: JSONObject, key: String) = YayinItem(o.getString("id"), o.str("baslik").orEmpty(), o.str("tur") != "muzik", o.str("kaynak_url").orEmpty(),
        o.str("kapak_url").orEmpty(), o.optInt("sure_sn"), o.optInt("kalinan_sn"), o.str("yerel_dosya_adi").orEmpty(), o.optLong("boyut"),
        o.str("cihaz") ?: "telefon", o.optLong("created").takeIf { it > 0 } ?: o.upd(), o.upd(), key)

    fun put(x: YayinItem) { val i = items.indexOfFirst { it.id == x.id }; if (i >= 0) items[i] = x else { items.add(x); items.sortByDescending { it.created } }; save() }
    fun drop(id: String) { items.removeAll { it.id == id }; save() }

    private fun web(u: String) = u.startsWith("http://", true) || u.startsWith("https://", true)

    /** Dosyanın indirildiği bağlantı ve kapağı (indirme geçmişinden). Bağlantıdan oynatılıyorsa kendisi. */
    private fun linkOf(ctx: Context, key: String): Pair<String, String?>? {
        if (web(key)) return key to null
        Dl.init(ctx)
        Dl.jobs.firstOrNull { it.file == key && web(it.url) }?.let { return it.url to it.thumb }
        Dl.history.firstOrNull { it.ok && it.file == key && web(it.url) }?.let { return it.url to null }
        // Dosya başka klasöre taşındıysa: aynı ad, tek eşleşme
        val name = File(key).name
        return Dl.history.filter { h -> h.ok && web(h.url) && h.file?.let { File(it).name } == name }.distinctBy { it.url }.singleOrNull()?.let { it.url to null }
    }

    private val YT = Regex("(?:youtube\\.com/.*[?&]v=|youtu\\.be/|youtube\\.com/shorts/)([A-Za-z0-9_-]{11})")
    private fun cover(url: String, thumb: String?): String =
        thumb?.takeIf { web(it) } ?: YT.find(url)?.let { "https://i.ytimg.com/vi/${it.groupValues[1]}/hqdefault.jpg" } ?: ""

    fun find(key: String): YayinItem? {
        load()
        return if (key.isEmpty()) null else items.firstOrNull { it.key == key || it.url == key }
    }

    /** Yayınlar; sonucu kullanıcıya söylenecek metin olarak döndürür. */
    private fun publish(ctx: Context, key: String, title: String, video: Boolean, durMs: Long, size: Long): String {
        if (key.isBlank()) return "Yayınlanacak bir şey yok"
        if (key.startsWith("/") && (key.startsWith(Library.privateDir(ctx).path) || key.startsWith(ctx.applicationInfo.dataDir))) return "Gizli klasördeki dosyalar yayınlanmaz"
        val link = linkOf(ctx, key)
        val url = link?.first.orEmpty().takeIf { it.length <= 2000 }.orEmpty()
        if (url.isNotEmpty()) items.firstOrNull { it.url == url }?.let { x -> if (x.key.isEmpty()) put(x.copy(key = key)); return "Zaten yayında" }
        val now = System.currentTimeMillis()
        val file = if (web(key)) "" else if (key.startsWith("content://")) Library.displayName(ctx, Uri.parse(key)) else File(key).name
        val dur = durMs.takeIf { it > 0 } ?: Prefs.dur(key)
        val len = size.takeIf { it > 0 } ?: if (key.startsWith("/")) File(key).length() else 0L
        put(YayinItem(UUID.randomUUID().toString(), title.ifBlank { file.ifBlank { url } }.take(500), video, url, cover(url, link?.second).take(2000),
            (dur / 1000).toInt(), (Prefs.pos(key) / 1000).toInt(), file.replace('/', '_').replace('\\', '_').take(300), len, "telefon", now, now, key))
        if (!Kopru.enabled || !Kopru.hasToken) return "Kaydedildi ama Köprü kapalı. Daha fazla ekranından açınca bilgisayara gider"
        Kopru.poke(ctx, 500)
        return if (url.isNotEmpty()) "Yayınlandı" else "Yayınlandı · bağlantısı yok, bilgisayar dosyayı telefondan alacak"
    }

    fun unpublish(ctx: Context, id: String) { load(); drop(id); Kopru.poke(ctx, 500) }

    fun toggle(ctx: Context, key: String, title: String, video: Boolean, durMs: Long, size: Long) {
        val cur = find(key)
        if (cur != null) { unpublish(ctx, cur.id); toast(ctx, "Yayından kaldırıldı") }
        else toast(ctx, publish(ctx, key, title, video, durMs, size))
    }

    /** Oynatma durunca, parça değişince ve uygulamadan çıkınca çağrılır; yalnızca yayındaki öğeler için kayıt gider. */
    fun onPos(key: String?, posMs: Long, durMs: Long, now: Boolean = false) {
        if (key.isNullOrEmpty() || posMs < 0) return
        val c = app ?: return
        main.post {
            val x = find(key) ?: (if (items.isEmpty()) null else linkOf(c, key)?.first?.let { u -> items.firstOrNull { it.url == u } }) ?: return@post
            val sn = (posMs / 1000).toInt()
            val dur = if (durMs > 0) (durMs / 1000).toInt() else x.sure
            if (kotlin.math.abs(sn - x.kalinan) >= 2 || (x.sure == 0 && dur > 0))
                put(x.copy(kalinan = sn, sure = dur, updated = maxOf(System.currentTimeMillis(), x.updated + 1)))
            else if (!now) return@post
            Kopru.poke(c, if (now) 0 else 1500)
        }
    }

    /** Bu telefonda oynatılacak anahtar: dosya duruyorsa dosya, yoksa bağlantı. */
    fun playKey(x: YayinItem): String? = when {
        x.key.startsWith("/") && File(x.key).isFile || x.key.startsWith("content://") -> x.key
        x.url.isNotEmpty() -> Dl.existing(x.url, !x.video) ?: x.url
        else -> null
    }

    /** Bilgisayardan gelen kalınan yer, bu telefondaki oynatma kaydına işlenir (o an çalan öğeye dokunulmaz). */
    fun applyPos(x: YayinItem) {
        val k = playKey(x) ?: return
        if (x.sure <= 0 || Engine.player?.currentMediaItem?.mediaId == k || Prefs.playedAt(k) > x.updated) return
        Prefs.savePos(k, x.kalinan * 1000L, x.sure * 1000L)
    }

    fun play(ctx: Context, x: YayinItem, scope: kotlinx.coroutines.CoroutineScope) {
        val k = playKey(x)
        when {
            k == null -> toast(ctx, "Bu dosya yalnızca bilgisayarda")
            k.startsWith("/") -> scope.launch { playFile(ctx, k) }
            else -> { applyPos(x); PlayerActivity.openKeys(ctx, listOf(k), listOf(x.baslik), 0) }
        }
    }
}

object KopruYayin : Table {
    override val path = "kadraj/yayinlar"

    override suspend fun local(): List<JSONObject> { Yayin.load(); return Yayin.items.map { Yayin.row(it) } }

    override suspend fun apply(rows: List<JSONObject>) {
        Yayin.load()
        for (r in rows) {
            val id = r.getString("id")
            val cur = Yayin.items.firstOrNull { it.id == id }
            // Yayından kaldırma her zaman kazanır: sonradan durdurulan oynatma kaydı diriltmesin
            if (r.isDeleted()) { if (cur != null) Yayin.drop(id); continue }
            if (cur != null && cur.updated >= r.upd()) continue
            val x = Yayin.from(r, cur?.key.orEmpty())
            Yayin.put(x)
            if (r.str("source") != "kadraj") Yayin.applyPos(x)
        }
    }
}

// ============================ Yayınlananlar ekranı ============================
@Composable
private fun YayinChip(text: String, icon: ImageVector, tint: Color = Accent) {
    Row(Modifier.clip(CircleShape).background(tint.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(13.dp))
        Text(text, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
fun YayinScreen(go: (Route) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Yayin.load(); Kopru.poke(ctx, 0) }
    var del by remember { mutableStateOf<YayinItem?>(null) }
    val list = Yayin.items
    val card = RoundedCornerShape(22.dp)
    Page("Yayınlananlar", back, actions = {
        IconButton(onClick = { scope.launch { toast(ctx, Kopru.syncNow(ctx)) } }) { Icon(Icons.Filled.Sync, "Eşitle") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clip(card).background(Brush.linearGradient(listOf(AccentDeep, Accent.copy(alpha = 0.35f))))
                    .pressable { go(Route.SendR) }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Computer, null, tint = Accent, modifier = Modifier.size(34.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Bilgisayara gönder", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Bağlantısı olmayan dosyalar yerel ağdan, PIN ile aktarılır.", color = Ink.copy(alpha = 0.8f), fontSize = 13.sp)
                    }
                }
            }
            if (!Kopru.enabled) item {
                Text("Köprü kapalı: yayınlar bilgisayara gitmiyor. Daha fazla ekranındaki Köprü kartından aç.", color = Color(0xFFFFB454), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            if (list.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Podcasts, null, tint = Muted, modifier = Modifier.size(52.dp))
                    Text("Henüz yayın yok", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
                    Text("Bir videonun ya da şarkının menüsünden Yayınla'ya dokun.", color = Muted, fontSize = 14.sp)
                }
            }
            items(list, key = { it.id }) { x ->
                Column(Modifier.fillMaxWidth().clip(card).background(Surf).border(1.dp, Line, card).pressable { Yayin.play(ctx, x, scope) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        YayinCover(x, if (x.video) Modifier.size(116.dp, 66.dp) else Modifier.size(66.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(x.baslik, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, lineHeight = 19.sp)
                            val time = if (x.kalinan > 0 && x.sure > 0) "${fmtTime(x.kalinan * 1000L)} / ${fmtTime(x.sure * 1000L)}" else if (x.sure > 0) fmtTime(x.sure * 1000L) else null
                            Text(listOfNotNull(time, if (x.boyut > 0) fmtSize(x.boyut) else null).joinToString(" · "), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                    if (x.sure > 0 && x.kalinan > 0) Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(Surf2)) {
                        Box(Modifier.fillMaxWidth((x.kalinan.toFloat() / x.sure).coerceIn(0f, 1f)).fillMaxHeight().background(Accent))
                    }
                    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (x.cihaz == "pc") YayinChip("Bilgisayar", Icons.Filled.Computer, Color(0xFF7CC4FF)) else YayinChip("Telefon", Icons.Filled.Smartphone)
                        if (x.url.isEmpty()) YayinChip("Bağlantısız", Icons.Filled.LinkOff, Color(0xFFFFB454))
                        Spacer(Modifier.weight(1f))
                        if (Yayin.playKey(x)?.startsWith("http") == true) IconButton(onClick = {
                            Dl.addSingles(ctx, listOf(Triple(x.url, x.baslik, x.kapak.ifEmpty { null })), DlOpts.defaults(!x.video)); toast(ctx, "İndirme başladı")
                        }) { Icon(Icons.Filled.Download, "İndir", tint = Muted) }
                        IconButton(onClick = { del = x }) { Icon(Icons.Filled.Close, "Yayından kaldır", tint = Muted) }
                    }
                }
            }
        }
    }
    del?.let { x ->
        AlertDialog(onDismissRequest = { del = null }, title = { Text("Yayından kaldırılsın mı?") },
            text = { Text("\"${x.baslik}\" iki cihazın listesinden de kalkar. Dosyalar silinmez.") },
            confirmButton = { TextButton(onClick = { Yayin.unpublish(ctx, x.id); del = null }) { Text("Kaldır") } },
            dismissButton = { TextButton(onClick = { del = null }) { Text("Vazgeç") } })
    }
}

@Composable
private fun YayinCover(x: YayinItem, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(AccentDeep, Surf2))), contentAlignment = Alignment.Center) {
        Icon(if (x.video) Icons.Filled.Movie else Icons.Filled.MusicNote, null, tint = Accent, modifier = Modifier.size(26.dp))
        if (x.kapak.isNotEmpty()) AsyncImage(x.kapak, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (x.key.startsWith("/") && x.video) Library.byKey(x.key)?.let { Thumb(it, Modifier.fillMaxSize(), showNew = false) }
        else if (x.key.startsWith("/")) Music.byKey(x.key)?.let { ArtImage(it.key, it.uri, it.path, Modifier.fillMaxSize()) }
    }
}
