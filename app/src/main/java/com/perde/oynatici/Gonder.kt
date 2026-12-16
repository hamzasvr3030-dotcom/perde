package com.perde.oynatici

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Yalnızca yerel ağ arayüzleri (Wi-Fi, hotspot, USB/Bluetooth paylaşımı). Mobil veri ve VPN hiç kullanılmaz. */
object LanNet {
    private val LOCAL = Regex("^(wlan|ap|swlan|softap|wifi|eth|rndis|usb|ncm|bt-pan|p2p).*")
    fun ips(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && LOCAL.matches(it.name) }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { n -> n.inetAddresses.toList().filter { it is Inet4Address && it.isSiteLocalAddress }.mapNotNull { it.hostAddress } }.distinct()
    } catch (_: Exception) { emptyList() }
}

data class SendFile(val key: String, val title: String, val video: Boolean, val size: Long, val durMs: Long)

/** "Bilgisayara gönder" modu: yalnızca seçilen dosyalar, PIN ile, yalnızca yerel ağda. */
object Sender {
    const val PORT = 8766
    const val IDLE_MS = 10 * 60_000L
    private const val MAX_FAIL = 5

    val files = mutableStateListOf<SendFile>()
    var running by mutableStateOf(false); private set
    var pin by mutableStateOf(""); private set
    var addrs by mutableStateOf(listOf<String>()); private set
    var paired by mutableStateOf(false); private set
    var active by mutableIntStateOf(0); private set
    var lastFile by mutableStateOf(""); private set
    var message by mutableStateOf(""); private set

    @Volatile private var snapshot: List<SendFile> = emptyList()
    private val servers = HashMap<String, Http>()
    private val tokens = Collections.synchronizedSet(HashSet<String>())
    private val fails = AtomicInteger()
    private val streams = AtomicInteger()
    @Volatile private var touched = 0L
    private val rnd = SecureRandom()
    private val main = Handler(Looper.getMainLooper())

    fun add(f: SendFile) { if (files.none { it.key == f.key }) files.add(f); changed() }
    fun remove(key: String) { files.removeAll { it.key == key }; changed() }
    private fun changed() { snapshot = files.toList(); touched = SystemClock.elapsedRealtime() }

    fun start(ctx: Context) {
        if (running) return
        // Bağlantısı olmayan yayınlar kendiliğinden listeye girer
        Yayin.load()
        Yayin.items.filter { it.url.isEmpty() && it.key.startsWith("/") && File(it.key).isFile }
            .forEach { add(SendFile(it.key, it.baslik, it.video, File(it.key).length(), it.sure * 1000L)) }
        pin = String.format(Locale.ROOT, "%06d", rnd.nextInt(1_000_000))
        tokens.clear(); fails.set(0); streams.set(0); active = 0; paired = false; lastFile = ""; message = ""
        changed()
        rebind(ctx)
        running = true
        val i = Intent(ctx, SendService::class.java)
        try { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        catch (e: Exception) { Report.err("Bilgisayara gönder", e); stop(ctx, "Başlatılamadı: ${e.message ?: "bilinmeyen hata"}") }
    }

    fun stop(ctx: Context, why: String = "") {
        synchronized(servers) { servers.values.forEach { s -> runCatching { s.stop() } }; servers.clear() }
        tokens.clear(); pin = ""; addrs = emptyList(); running = false; paired = false; active = 0; message = why
        ctx.stopService(Intent(ctx, SendService::class.java))
    }

    /** Ağ değişince (hotspot açıldı/kapandı) sunucuyu yeni adreslere taşır. */
    private fun rebind(ctx: Context) = synchronized(servers) {
        val want = LanNet.ips()
        (servers.keys - want.toSet()).toList().forEach { k -> runCatching { servers.remove(k)?.stop() } }
        want.filter { servers[it]?.isAlive != true }.forEach { ip ->
            val h = Http(ctx.applicationContext, ip)
            runCatching { h.start(30_000, false) }.onSuccess { servers[ip] = h }.onFailure { Report.err("Bilgisayara gönder sunucusu", it) }
        }
        addrs = servers.keys.sorted()
    }

    /** Servisten her 2 saniyede bir. Kapanma sebebi varsa döner. */
    fun tick(ctx: Context): String? {
        rebind(ctx)
        active = streams.get()
        return when {
            fails.get() >= MAX_FAIL -> "Çok fazla yanlış PIN denendi, güvenlik için kapatıldı"
            SystemClock.elapsedRealtime() - touched > IDLE_MS -> "10 dakika işlem olmadığı için kapandı"
            else -> null
        }
    }
    val leftMs get() = (IDLE_MS - (SystemClock.elapsedRealtime() - touched)).coerceAtLeast(0)

    private class Http(val ctx: Context, host: String) : NanoHTTPD(host, PORT) {
        private fun json(o: JSONObject, st: Response.Status = Response.Status.OK): Response =
            newFixedLengthResponse(st, "application/json; charset=utf-8", o.toString()).apply { addHeader("Cache-Control", "no-store") }
        private fun err(st: Response.Status, m: String) = json(JSONObject().put("error", m), st)

        override fun serve(s: IHTTPSession): Response = try { route(s) } catch (e: Exception) { err(Response.Status.INTERNAL_ERROR, e.message ?: "hata") }

        private fun route(s: IHTTPSession): Response {
            if (s.uri == "/kadraj") return json(JSONObject().put("app", "kadraj").put("ad", Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL))
            if (s.uri == "/giris") return login(s)
            val tok = s.headers["x-token"] ?: s.parameters["t"]?.firstOrNull()
            if (tok == null || tok !in tokens) return err(Response.Status.UNAUTHORIZED, "PIN gerekli")
            touched = SystemClock.elapsedRealtime()
            return when (s.uri) {
                "/liste" -> list()
                "/dosya" -> file(s)
                else -> err(Response.Status.NOT_FOUND, "bulunamadı")
            }
        }

        private fun login(s: IHTTPSession): Response {
            if (s.method != Method.POST) return err(Response.Status.METHOD_NOT_ALLOWED, "POST gerekli")
            synchronized(fails) {
                val p = pin
                if (fails.get() >= MAX_FAIL || p.isEmpty()) return err(Response.Status.FORBIDDEN, "Mod kapandı; telefonda yeniden başlat")
                if (s.headers["x-pin"] != p) {
                    val left = MAX_FAIL - fails.incrementAndGet()
                    return err(Response.Status.UNAUTHORIZED, if (left > 0) "PIN yanlış ($left deneme kaldı)" else "PIN yanlış, telefondaki mod kapandı")
                }
                fails.set(0)
            }
            val t = ByteArray(24).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
            tokens += t; touched = SystemClock.elapsedRealtime()
            main.post { paired = true }
            return json(JSONObject().put("token", t))
        }

        private fun list(): Response {
            val a = JSONArray()
            val pub = Yayin.items.toList()
            snapshot.forEach { f ->
                a.put(JSONObject().put("id", idOf(f.key)).put("ad", nameOf(f)).put("baslik", f.title).put("tur", if (f.video) "video" else "muzik")
                    .put("boyut", f.size).put("sure_sn", f.durMs / 1000).put("kalinan_sn", Prefs.pos(f.key) / 1000)
                    .put("yayin_id", pub.firstOrNull { it.key == f.key }?.id ?: ""))
            }
            return json(JSONObject().put("dosyalar", a))
        }

        private fun idOf(key: String) = Integer.toHexString(key.hashCode()) + "-" + key.length
        private fun nameOf(f: SendFile) = if (f.key.startsWith("content://")) Library.displayName(ctx, Uri.parse(f.key)) else File(f.key).name

        private fun file(s: IHTTPSession): Response {
            val id = s.parameters["id"]?.firstOrNull()
            val f = snapshot.firstOrNull { idOf(it.key) == id } ?: return err(Response.Status.NOT_FOUND, "Dosya listede değil")
            val uri = if (f.key.startsWith("content://")) Uri.parse(f.key) else null
            val len = if (uri != null) ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L else File(f.key).length()
            if (len <= 0) return err(Response.Status.NOT_FOUND, "Dosya okunamadı")
            var start = 0L; var end = len - 1; var part = false
            s.headers["range"]?.let { Regex("bytes=(\\d*)-(\\d*)").matchEntire(it.trim()) }?.let { m ->
                val a = m.groupValues[1].toLongOrNull(); val b = m.groupValues[2].toLongOrNull()
                if (a != null) { start = a; end = minOf(b ?: end, len - 1); part = true }
                else if (b != null) { start = (len - b).coerceAtLeast(0); part = true }
            }
            if (start > end) return err(Response.Status.RANGE_NOT_SATISFIABLE, "aralık geçersiz").apply { addHeader("Content-Range", "bytes */$len") }
            val raw: InputStream = if (uri != null) ctx.contentResolver.openInputStream(uri)!!.also { i -> var k = start; while (k > 0) { val n = i.skip(k); if (n <= 0) break; k -= n } }
                else FileInputStream(f.key).also { it.channel.position(start) }
            main.post { lastFile = f.title }
            val r = newFixedLengthResponse(if (part) Response.Status.PARTIAL_CONTENT else Response.Status.OK, "application/octet-stream", Live(raw), end - start + 1)
            if (part) r.addHeader("Content-Range", "bytes $start-$end/$len")
            r.addHeader("Accept-Ranges", "bytes")
            r.addHeader("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(nameOf(f), "UTF-8").replace("+", "%20"))
            return r
        }
    }

    /** Okundukça "işlem var" sayılır: süren aktarım 10 dakika sınırına takılmaz. */
    private class Live(i: InputStream) : FilterInputStream(i) {
        private var open = true
        init { streams.incrementAndGet() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { touched = SystemClock.elapsedRealtime(); return super.read(b, off, len) }
        override fun close() { if (open) { open = false; streams.decrementAndGet() }; super.close() }
    }
}

/** Ekran kapansa da aktarım sürsün diye bildirimli servis; mod kapanınca durur. */
class SendService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private val nm by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    override fun onBind(intent: Intent?): IBinder? = null

    private fun notif(): Notification {
        val open = PendingIntent.getActivity(this, 61, Intent(this, MainActivity::class.java).putExtra("openSend", true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val close = PendingIntent.getService(this, 62, Intent(this, SendService::class.java).setAction("kapat"), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "send").setSmallIcon(R.drawable.ic_download).setContentTitle("Bilgisayara gönder açık")
            .setContentText(if (Sender.active > 0) "Aktarılıyor: ${Sender.lastFile}" else "Bilgisayar bekleniyor · ${Sender.files.size} dosya")
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open).addAction(0, "Kapat", close).build()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!Sender.running) { stopSelf(); return }
            val why = Sender.tick(this@SendService)
            if (why != null) { Sender.stop(this@SendService, why); return }
            nm.notify(61, notif())
            h.postDelayed(this, 2000)
        }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("send", "Bilgisayara gönder", NotificationManager.IMPORTANCE_LOW))
        try { ServiceCompat.startForeground(this, 61, notif(), if (Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0) }
        catch (e: Exception) { Report.err("Bilgisayara gönder servisi", e); Sender.stop(this, "Başlatılamadı"); return START_NOT_STICKY }
        if (i?.action == "kapat" || !Sender.running) { Sender.stop(this); stopSelf(); return START_NOT_STICKY }
        if (wake == null) {
            wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kadraj:gonder").apply { setReferenceCounted(false); acquire(6 * 3600_000L) }
            @Suppress("DEPRECATION")
            wifi = runCatching { (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "kadraj:gonder").apply { acquire() } }.getOrNull()
        }
        h.removeCallbacks(tick); h.post(tick)
        return START_NOT_STICKY
    }

    /** Android 15: dataSync süresi dolarsa düzgün kapan. */
    override fun onTimeout(startId: Int, fgsType: Int) { Sender.stop(this, "Android süre sınırı nedeniyle kapandı"); stopSelf() }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        runCatching { wake?.release() }; runCatching { wifi?.release() }
        if (Sender.running) Sender.stop(this)
        super.onDestroy()
    }
}

// ============================ Bilgisayara gönder ekranı ============================
@Composable
fun SendScreen(vm: LibVM, back: () -> Unit) {
    val ctx = LocalContext.current
    var pick by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(Sender.IDLE_MS) }
    LaunchedEffect(Sender.running) { while (Sender.running) { left = Sender.leftMs; delay(1000) } }
    val shape = RoundedCornerShape(24.dp)
    val row = RoundedCornerShape(18.dp)
    val warn = Color(0xFFFFB454)
    Page("Bilgisayara gönder", back) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(AccentDeep, Surf))).border(1.dp, Line, shape).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!Sender.running) {
                        Icon(Icons.Filled.Computer, null, tint = Accent, modifier = Modifier.size(54.dp))
                        Text("Dosyalar internete çıkmaz", fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.padding(top = 10.dp))
                        Text("Telefonun hotspot'unu aç ve bilgisayarı ona bağla, ya da ikisi aynı Wi-Fi'da olsun. Sonra modu başlat.", color = Muted, fontSize = 14.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                        if (Sender.message.isNotEmpty()) Text(Sender.message, color = warn, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                        Button(onClick = { Sender.start(ctx) }, modifier = Modifier.padding(top = 16.dp).fillMaxWidth()) { Text("Başlat", fontWeight = FontWeight.Bold) }
                    } else {
                        Text("PIN", color = Muted, fontSize = 13.sp, letterSpacing = 3.sp)
                        Text(Sender.pin.chunked(3).joinToString(" "), fontSize = 46.sp, fontWeight = FontWeight.Black, color = Accent, fontFamily = FontFamily.Monospace)
                        if (Sender.addrs.isEmpty()) Text("Yerel ağ yok. Hotspot'u aç ya da Wi-Fi'a bağlan; bu ekran kendiliğinden algılar.", color = warn, textAlign = TextAlign.Center, fontSize = 14.sp)
                        else Sender.addrs.forEach { Text("$it:${Sender.PORT}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace) }
                        Text(when {
                            Sender.active > 0 -> "Aktarılıyor: ${Sender.lastFile}"
                            Sender.paired -> "Bilgisayar bağlandı"
                            else -> "Bilgisayardaki Kadraj'da Telefondan al'a bas"
                        }, color = Ink.copy(alpha = 0.85f), fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
                        if (Sender.active == 0) Text("İşlem olmazsa ${fmtTime(left)} sonra kapanır", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        OutlinedButton(onClick = { Sender.stop(ctx) }, modifier = Modifier.padding(top = 14.dp).fillMaxWidth()) { Text("Kapat") }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gönderilecek dosyalar · ${Sender.files.size}", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    TextButton(onClick = { pick = true }) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text("Dosya ekle") }
                }
            }
            if (Sender.files.isEmpty()) item {
                Text("Yalnızca buraya eklediğin dosyalar bilgisayardan görünür. Bağlantısı olmayan yayınlar mod başlayınca kendiliğinden eklenir.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            items(Sender.files, key = { it.key }) { f ->
                Row(Modifier.fillMaxWidth().clip(row).background(Surf).border(1.dp, Line, row).padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (f.video) Icons.Filled.Movie else Icons.Filled.MusicNote, null, tint = Accent)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        Text(listOfNotNull(fmtSize(f.size), if (f.durMs > 0) fmtTime(f.durMs) else null).joinToString(" · "), color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { Sender.remove(f.key) }) { Icon(Icons.Filled.Close, "Çıkar", tint = Muted) }
                }
            }
        }
    }
    if (pick) SendPicker(vm) { pick = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendPicker(vm: LibVM, dismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var music by remember { mutableStateOf(false) }
    val list = remember(q, music, vm.videos, vm.songs) {
        (if (music) vm.songs.map { SendFile(it.key, if (it.artist.isBlank()) it.title else "${it.artist} - ${it.title}", false, it.size, it.duration) }
        else vm.videos.sortedByDescending { it.dateAdded }.map { SendFile(it.key, it.title, true, it.size, it.duration) })
            .filter { q.isBlank() || it.title.contains(q, true) }
    }
    fun flip(f: SendFile) { if (Sender.files.any { it.key == f.key }) Sender.remove(f.key) else Sender.add(f) }
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Surf, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            PillSwitch(listOf("Videolar", "Müzik"), if (music) 1 else 0) { music = it == 1 }
            OutlinedTextField(q, { q = it }, placeholder = { Text("Ara") }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.key }) { f ->
                    Row(Modifier.fillMaxWidth().clickable { flip(f) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(Sender.files.any { it.key == f.key }, { flip(f) })
                        Column(Modifier.weight(1f)) { Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(fmtSize(f.size), color = Muted, fontSize = 12.sp) }
                    }
                }
            }
            Button(onClick = dismiss, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Tamam · ${Sender.files.size} dosya") }
        }
    }
}
