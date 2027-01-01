package com.perde.oynatici

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Kadraj 3.0 renkleri ve yazı tipi. */
object K3 {
    val Ink0 = Color(0xFF1E2326)
    val Ink1 = Color(0xFF2A3034)
    val Violet = Color(0xFFE3E7E8)
    val Pink = Color(0xFFD69A83)
    val Paper = Color(0xFFE6E8E9)
    val Inter = Yazi4.Govde
    val grad get() = Brush.linearGradient(listOf(Violet, Pink))

    // ---- ayarlar ----
    var ecoTheme by BoolP("k3EcoTheme", true)
    var devEq by BoolP("k3DevEq", true)
    var focusList by LongP("k3FocusList", 0L)
    var focusAuto by BoolP("k3FocusAuto", true)
    var lessonWords by StrP("k3Lesson", "ders,lesson,eğitim,egitim,kurs,course,lecture,tutorial,konu anlatım")
    var tmdbKey by StrP("k3Tmdb", "")
    var ruleExclude by StrP("k3RuleEx", "")
    var ruleInclude by StrP("k3RuleIn", "")
    var ruleMaxMin by IntP("k3RuleMax", 0)
    var ruleMinMin by IntP("k3RuleMin", 0)

    /** Ders/eğitim videosu mu (Seyir'e "ders" olarak gider). */
    fun isLesson(key: String): Boolean {
        val k = key.lowercase(Locale("tr"))
        return lessonWords.split(',').map { it.trim().lowercase(Locale("tr")) }.any { it.isNotEmpty() && it in k }
    }

    private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    fun dayKey(epochDay: Long): String = dayFmt.format(Date(epochDay * 86_400_000L + 12 * 3_600_000L))

    /** O gün izlenen eğlence/ders dakikaları. */
    fun watch(epochDay: Long): Pair<Int, Int> {
        val d = dayKey(epochDay)
        val v = Prefs.sp.getLong("stv:$d", 0); val l = Prefs.sp.getLong("stl:$d", 0).coerceAtMost(v)
        return ((v - l) / 60_000).toInt() to (l / 60_000).toInt()
    }

    /** O günün en çok dinlenen şarkısı. */
    fun song(epochDay: Long): Pair<String, String>? {
        val cal = Calendar.getInstance().apply { timeInMillis = epochDay * 86_400_000L + 12 * 3_600_000L; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val from = cal.timeInMillis; val to = from + 86_400_000L
        val l = ListenLog.all().filter { !it.video && it.at in from until to }
        val top = l.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.first() ?: return null
        return top.title to top.artist
    }

    /** İndirme kuralları: takip edilen listelerde hangi yeni öğeler sayılsın. */
    fun allow(e: Web.Entry): Boolean {
        val t = e.title.lowercase(Locale("tr"))
        fun words(s: String) = s.split(',').map { it.trim().lowercase(Locale("tr")) }.filter { it.isNotEmpty() }
        if (words(ruleExclude).any { it in t }) return false
        val inc = words(ruleInclude)
        if (inc.isNotEmpty() && inc.none { it in t }) return false
        val m = e.durationSec / 60
        if (ruleMaxMin > 0 && e.durationSec > 0 && m > ruleMaxMin) return false
        if (ruleMinMin > 0 && e.durationSec > 0 && m < ruleMinMin) return false
        return true
    }
    val rulesOn get() = ruleExclude.isNotBlank() || ruleInclude.isNotBlank() || ruleMaxMin > 0 || ruleMinMin > 0

    // ---- Kasa ----
    fun initKasa(app: android.app.Application) {
        kasa.sdk.KasaSdk.init(app, backup = { out -> backup(app, out) }, restore = { inp -> restore(app, inp) })
        Thread {
            runCatching {
                val t = kasa.sdk.KasaSdk.theme(app)
                Handler(Looper.getMainLooper()).post { ThemeState.eco = if (t != null && ecoTheme) Color(t.accent) else null }
            }
        }.start()
    }

    private fun backup(c: Context, out: OutputStream) {
        Prefs.sp.edit().commit()
        ZipOutputStream(out).use { z ->
            val prefs = File(c.applicationInfo.dataDir, "shared_prefs/perde.xml")
            if (prefs.exists()) { z.putNextEntry(ZipEntry("prefs/perde.xml")); prefs.inputStream().use { it.copyTo(z) }; z.closeEntry() }
            c.filesDir.listFiles()?.filter { it.isFile && it.extension == "json" }?.forEach { f ->
                z.putNextEntry(ZipEntry("files/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
    }

    private fun restore(c: Context, inp: InputStream) {
        ZipInputStream(inp).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name
                if (n.contains("..")) continue
                val dst = when {
                    n == "prefs/perde.xml" -> File(c.applicationInfo.dataDir, "shared_prefs/perde.xml")
                    n.startsWith("files/") && !n.substring(6).contains('/') -> File(c.filesDir, n.substring(6))
                    else -> null
                } ?: continue
                dst.parentFile?.mkdirs()
                dst.outputStream().use { z.copyTo(it) }
            }
        }
        Prefs.init(c)
    }
}

/** Ekosistem sağlayıcısı: İz (günün şarkısı) ve Seyir (izleme dakikaları) buradan okur. */
class EcoProvider : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val c = context ?: return null
        if (!kasa.sdk.KasaSdk.trusted(c, callingPackage)) return null
        if (!Prefs.isInit()) Prefs.init(c)
        val day = arg?.toLongOrNull() ?: (System.currentTimeMillis() / 86_400_000L)
        return when (method) {
            "song" -> {
                if (ListenLog.all().isEmpty()) ListenLog.loadNow(c)
                K3.song(day)?.let { (t, a) -> Bundle().apply { putString("title", t); putString("artist", a) } } ?: Bundle()
            }
            // Eşik kilit ekranı: çalan parça ve küçük kapağı
            "calan" -> Bundle().apply {
                putBoolean("var", NowState.hasItem && NowState.isMusic); putBoolean("caliyor", NowState.playing); putString("title", NowState.title); putString("artist", NowState.artist); putString("key", NowState.key)
                if (NowState.hasItem && extras?.getString("key") != NowState.key) MusicWidget.loadArt(c, NowState.key)?.let { b -> putByteArray("art", java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()) }
            }
            "watch" -> { Stats.flush(); val (f, l) = K3.watch(day); Bundle().apply { putInt("fun", f); putInt("lesson", l) } }
            else -> null
        }
    }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/** Rota odak oturumu başlayınca odak listesini çalar, bitince durdurur. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!Prefs.isInit()) Prefs.init(c)
        if (!K3.focusAuto) return
        when (i.action) {
            "com.rota.action.FOCUS_START" -> {
                val pl = Playlists.all().firstOrNull { it.id == K3.focusList }
                val pending = goAsync()
                Thread {
                    try {
                        if (Music.cache.isEmpty()) Music.load(c)
                        val songs = pl?.items?.mapNotNull { Music.byKey(it) }?.takeIf { it.isNotEmpty() } ?: Music.cache
                        val name = if (pl != null && songs !== Music.cache) "\"${pl.name}\" listesi" else "Tüm müzikler"
                        val min = i.getIntExtra("minutes", 0)
                        if (songs.isNotEmpty()) Handler(Looper.getMainLooper()).post {
                            runCatching { Engine.playSongs(c, songs, songs.indices.random(), shuffle = true); focusPlaying = true }
                            notify(c, "Odak başladı" + (if (min > 0) " · $min dk" else ""), "$name karışık çalıyor")
                        }
                    } finally { pending.finish() }
                }.start()
            }
            "com.rota.action.FOCUS_END" -> if (focusPlaying) { runCatching { Engine.player?.pause() }; focusPlaying = false; notify(c, "Odak bitti", "Müzik durduruldu — iyi iş!") }
        }
    }

    private fun notify(c: Context, t: String, s: String) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("focus", "Odak müziği", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "focus").setSmallIcon(R.drawable.ic_play).setContentTitle(t).setContentText(s).setContentIntent(pi).setAutoCancel(true).build()
        runCatching { nm.notify(7301, n) }
    }

    companion object { @Volatile var focusPlaying = false }
}

/** Kulaklık/hoparlör değişince o cihaza kaydedilmiş ekolayzer ayarını yükler. */
object DeviceEq {
    var current = "speaker"
    var currentName by mutableStateOf("Telefon hoparlörü")
    private var am: AudioManager? = null

    fun start(c: Context) {
        val a = c.getSystemService(AudioManager::class.java) ?: return
        am = a
        detect().let { current = it.first; currentName = it.second }
        a.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) = changed(c)
            override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) = changed(c)
        }, Handler(Looper.getMainLooper()))
    }

    private fun detect(): Pair<String, String> {
        val outs = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return "speaker" to "Telefon hoparlörü"
        val pri = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        for (t in pri) outs.firstOrNull { it.type == t }?.let { d ->
            val n = d.productName?.toString()?.takeIf { it.isNotBlank() } ?: if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET) "Kablolu kulaklık" else "Kulaklık"
            return "$t:$n" to n
        }
        return "speaker" to "Telefon hoparlörü"
    }

    fun save(dev: String = current) {
        Prefs.sp.edit().putString("deq:$dev", "${Prefs.eqOn},${Prefs.eqPreset},${Prefs.bass}|${Prefs.eqBands}").apply()
    }

    private fun load(dev: String): Boolean {
        val s = Prefs.sp.getString("deq:$dev", null) ?: return false
        val (head, bands) = s.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val h = head.split(',')
        Prefs.eqOn = h.getOrNull(0) == "true"; Prefs.eqPreset = h.getOrNull(1)?.toIntOrNull() ?: -1; Prefs.bass = h.getOrNull(2)?.toIntOrNull() ?: 0
        Prefs.eqBands = bands
        return true
    }

    private fun changed(c: Context) {
        val (id, name) = detect()
        if (id == current) return
        if (K3.devEq) {
            save(current)
            if (load(id)) { runCatching { Engine.applyEq() }; toast(c, "$name için ekolayzer ayarı yüklendi") }
        }
        current = id; currentName = name
    }
}

// ---------------- Diziler ve filmler ----------------

data class Episode(val v: Video, val show: String, val season: Int, val ep: Int) { val code get() = "S%02dE%02d".format(season, ep) }

object Series {
    private val RX = Regex("(?i)^(.*?)[\\s._\\-\\[(]*s(\\d{1,2})[\\s._-]?e(\\d{1,3})")
    private val RX2 = Regex("(?i)^(.*?)[\\s._\\-]+(\\d{1,2})x(\\d{1,3})\\b")
    private val RX3 = Regex("(?i)^(.*?)[\\s._\\-]+(\\d{1,2})\\.?\\s*sezon[\\s._-]*(\\d{1,3})\\.?\\s*bölüm")

    fun parse(v: Video): Episode? {
        val n = v.title
        val m = RX.find(n) ?: RX2.find(n) ?: RX3.find(n) ?: return null
        val show = clean(m.groupValues[1]).ifEmpty { clean(File(v.folder).name) }
        if (show.isEmpty()) return null
        return Episode(v, show, m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    fun clean(s: String) = s.replace(Regex("[._]+"), " ").replace(Regex("\\[.*?]|\\(.*?\\)"), " ").replace(Regex("\\s+"), " ").trim(' ', '-')
        .split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale("tr")) } }

    fun shows(videos: List<Video>): List<Pair<String, List<Episode>>> =
        videos.mapNotNull { parse(it) }.groupBy { it.show.lowercase(Locale("tr")) }
            .map { (_, l) -> l.first().show to l.sortedWith(compareBy({ it.season }, { it.ep })) }
            .sortedByDescending { (_, l) -> l.maxOf { Prefs.playedAt(it.v.key).coerceAtLeast(it.v.dateAdded * 1000) } }

    /** Bölüm olmayan, 60 dakikadan uzun videolar film sayılır. */
    fun films(videos: List<Video>): List<Video> = videos.filter { it.duration >= 60 * 60_000L && parse(it) == null }.sortedByDescending { it.dateAdded }

    fun filmTitle(v: Video): String = clean(v.title.replace(Regex("(?i)(1080p|720p|2160p|4k|x264|x265|hevc|web-?dl|bluray|brrip|hdrip).*$"), ""))

    /** İsteğe bağlı TMDB bilgisi (afiş + özet). Anahtar yoksa hiç internete çıkılmaz. */
    suspend fun meta(name: String, tv: Boolean): Pair<String?, String?>? = withContext(Dispatchers.IO) {
        val key = K3.tmdbKey.trim()
        if (key.isEmpty()) return@withContext null
        val ck = "tmdb:${if (tv) "t" else "m"}:${name.lowercase()}"
        Prefs.sp.getString(ck, null)?.let { val o = JSONObject(it); return@withContext o.optString("p").ifEmpty { null } to o.optString("o").ifEmpty { null } }
        try {
            val q = URLEncoder.encode(name.replace(Regex("\\b(19|20)\\d{2}\\b"), "").trim(), "UTF-8")
            val c = URL("https://api.themoviedb.org/3/search/${if (tv) "tv" else "movie"}?api_key=$key&language=tr-TR&query=$q").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val r = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("results")?.optJSONObject(0)
            val p = r?.optString("poster_path")?.takeIf { it.isNotEmpty() && it != "null" }?.let { "https://image.tmdb.org/t/p/w342$it" }
            val o = r?.optString("overview")?.takeIf { it.isNotEmpty() }
            Prefs.sp.edit().putString(ck, JSONObject().put("p", p ?: "").put("o", o ?: "").toString()).apply()
            p to o
        } catch (_: Exception) { null }
    }
}

@Composable
fun SeriesScreen(vm: LibVM, go: (Route) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val shows = remember(vm.videos, vm.ver) { Series.shows(vm.videos) }
    val films = remember(vm.videos, vm.ver) { Series.films(vm.videos) }
    Page("Diziler ve filmler", back) {
        Column(Modifier.fillMaxSize()) {
            TabRow(tab, containerColor = Color.Transparent) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Diziler (${shows.size})") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Filmler (${films.size})") })
            }
            if (tab == 0) {
                if (shows.isEmpty()) Empty(Icons.Filled.Tv, "Dizi bulunamadı.\nDosya adları \"Dizi Adı S01E03\" ya da \"1x03\" biçiminde olursa bölümler kendiliğinden gruplanır.")
                else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.first }) { (name, eps) -> ShowCard(name, eps) { go(Route.ShowR(name)) } }
                }
            } else {
                if (films.isEmpty()) Empty(Icons.Filled.Movie, "60 dakikadan uzun video bulunamadı.")
                else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(films, key = { it.key }) { v ->
                        val t = remember(v.key) { Series.filmTitle(v) }
                        PosterRow(t, false, "${fmtTime(v.duration)} · ${fmtSize(v.size)}", Prefs.played(v.key), { Thumb(v, Modifier.fillMaxSize(), false) }) {
                            PlayerActivity.open(ctx, listOf(v), 0)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowCard(name: String, eps: List<Episode>, onClick: () -> Unit) {
    val next = eps.firstOrNull { !Prefs.played(it.v.key) }
    val seasons = eps.map { it.season }.distinct().size
    PosterRow(name, true, "$seasons sezon · ${eps.size} bölüm" + (next?.let { " · sıradaki ${it.code}" } ?: " · bitti"), next == null,
        { Thumb((next ?: eps.last()).v, Modifier.fillMaxSize(), false) }, onClick)
}

@Composable
private fun PosterRow(name: String, tv: Boolean, sub: String, done: Boolean, fallback: @Composable () -> Unit, onClick: () -> Unit) {
    var meta by remember(name) { mutableStateOf<Pair<String?, String?>?>(null) }
    LaunchedEffect(name) { meta = Series.meta(name, tv) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Rad)).background(Surf).clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(if (meta?.first != null) 70.dp else 120.dp).aspectRatio(if (meta?.first != null) 2 / 3f else 16 / 9f).clip(RoundedCornerShape(10.dp)).background(Surf2)) {
            meta?.first?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: fallback()
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub, color = if (done) Muted else Accent, fontSize = 13.sp)
            meta?.second?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

@Composable
fun ShowScreen(vm: LibVM, name: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val eps = remember(vm.videos, vm.ver) { Series.shows(vm.videos).firstOrNull { it.first == name }?.second ?: emptyList() }
    var meta by remember(name) { mutableStateOf<Pair<String?, String?>?>(null) }
    LaunchedEffect(name) { meta = Series.meta(name, true) }
    Page(name, back) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            meta?.second?.let { o -> item { Text(o, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) } }
            val next = eps.indexOfFirst { !Prefs.played(it.v.key) }
            if (next >= 0) item {
                Button(onClick = { PlayerActivity.open(ctx, eps.map { it.v }, next) }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("${eps[next].code} ile devam et")
                }
            }
            eps.groupBy { it.season }.forEach { (s, l) ->
                item { SectionHeader("$s. sezon") }
                items(l, key = { it.v.key }) { e ->
                    val i = eps.indexOf(e)
                    Row(Modifier.fillMaxWidth().clickable { PlayerActivity.open(ctx, eps.map { it.v }, i) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(128.dp).aspectRatio(16 / 9f).clip(RoundedCornerShape(10.dp))) { Thumb(e.v, Modifier.fillMaxSize(), false) }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("${e.ep}. bölüm", fontWeight = FontWeight.SemiBold)
                            Text("${e.code} · ${fmtTime(e.v.duration)}", color = Muted, fontSize = 12.sp)
                        }
                        if (Prefs.played(e.v.key)) Icon(Icons.Filled.CheckCircle, "İzlendi", tint = Accent)
                    }
                }
            }
        }
    }
}

// ---------------- Çift altyazı ve kelime kaydetme ----------------

data class Cue2(val start: Long, val end: Long, val text: String)

object DualSubs {
    private val TS = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")
    private val TS2 = Regex("(\\d{2}):(\\d{2})[.](\\d{3})\\s*-->\\s*(\\d{2}):(\\d{2})[.](\\d{3})")

    fun parse(f: File): List<Cue2> {
        val text = Subs.decode(f.readBytes(), Prefs.subEnc).replace("\r", "")
        val out = ArrayList<Cue2>()
        text.split(Regex("\n\\s*\n")).forEach { block ->
            val lines = block.trim().lines()
            val i = lines.indexOfFirst { "-->" in it }
            if (i < 0) return@forEach
            val (s, e) = TS.find(lines[i])?.groupValues?.let { g ->
                ms(g[1], g[2], g[3], g[4]) to ms(g[5], g[6], g[7], g[8])
            } ?: TS2.find(lines[i])?.groupValues?.let { g -> ms("0", g[1], g[2], g[3]) to ms("0", g[4], g[5], g[6]) } ?: return@forEach
            val t = lines.drop(i + 1).joinToString("\n").replace(Regex("<[^>]+>|\\{[^}]+}"), "").trim()
            if (t.isNotEmpty()) out += Cue2(s, e, t)
        }
        return out.sortedBy { it.start }
    }

    private fun ms(h: String, m: String, s: String, f: String) = ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').take(3).toLong()

    fun at(l: List<Cue2>, pos: Long): String = l.lastOrNull { it.start <= pos }?.takeIf { it.end >= pos }?.text ?: ""

    fun words(s: String): List<String> = s.split(Regex("[^\\p{L}'’-]+")).map { it.trim('\'', '’', '-') }.filter { it.length > 1 }.distinct()

    /** Nüsha'nın ortak kelime listesine ekler. */
    fun saveWord(c: Context, word: String, meaning: String, ctxLine: String): Boolean = try {
        c.contentResolver.insert(Uri.parse("content://com.nusha.okuyucu.words"), ContentValues().apply {
            put("word", word); put("meaning", meaning); put("source", "Kadraj"); put("context", ctxLine)
        }) != null
    } catch (_: Exception) { false }.also { ok ->
        if (!ok) {
            // Nüsha yoksa kelime Kadraj'da kalır
            val a = JSONArray(Prefs.sp.getString("k3Words", "[]"))
            a.put(JSONObject().put("w", word).put("m", meaning).put("c", ctxLine).put("t", System.currentTimeMillis()))
            Prefs.sp.edit().putString("k3Words", a.toString()).apply()
        }
    }
}

@Composable
fun DualSubOverlay(a: PlayerActivity, modifier: Modifier) {
    val ui = a.ui
    if (ui.sub2.isEmpty() || ui.inPip) return
    val line = remember(ui.pos, ui.sub2) { DualSubs.at(ui.sub2, ui.pos) }
    if (line.isEmpty()) return
    Text(line, color = Color(0xFFFFE08A), fontSize = (16 * Prefs.subScale).sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x88000000))
            .clickable { a.player.pause(); ui.sheet = Sheet.WORDS }.padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
fun SecondSubSection(a: PlayerActivity) {
    val ui = a.ui
    val k = a.curKey()
    val sibs = remember(k) { k?.takeIf { it.startsWith("/") }?.let { Subs.siblings(File(it)) } ?: emptyList() }
    Section("İkinci altyazı (çift dil)")
    if (sibs.isEmpty()) { Text("Videonun yanında başka altyazı dosyası yok. İki dilde izlemek için ikinci .srt dosyasını videoyla aynı klasöre koy.", color = Muted, fontSize = 13.sp); return }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(ui.sub2Name.isEmpty(), { ui.sub2 = emptyList(); ui.sub2Name = "" }, label = { Text("Kapalı") })
        sibs.forEach { f ->
            FilterChip(ui.sub2Name == f.name, {
                val l = runCatching { DualSubs.parse(f) }.getOrDefault(emptyList())
                if (l.isEmpty()) a.toast("Bu dosya okunamadı") else { ui.sub2 = l; ui.sub2Name = f.name }
            }, label = { Text(f.name.removePrefix(File(k!!).nameWithoutExtension).trim('.', ' ', '_', '-').ifEmpty { f.name }, maxLines = 1) })
        }
    }
    Text("Sarı satır üstte görünür. Satıra dokununca video durur ve kelimeyi Nüsha'ya kaydedebilirsin.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
fun WordsSheet(a: PlayerActivity) {
    val ui = a.ui
    val ctx = LocalContext.current
    val l1 = remember { ui.cueText }
    val l2 = remember { DualSubs.at(ui.sub2, ui.pos) }
    var pick by remember { mutableStateOf<String?>(null) }
    var meaning by remember { mutableStateOf("") }
    SheetTitle("Altyazıdan kelime kaydet")
    if (l1.isBlank() && l2.isBlank()) { Text("Şu an ekranda altyazı yok.", color = Muted); return }
    listOf(l1, l2).filter { it.isNotBlank() }.forEach { line ->
        Text(line, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DualSubs.words(line).forEach { w -> FilterChip(pick == w, { pick = w; meaning = "" }, label = { Text(w) }) }
        }
    }
    pick?.let { w ->
        OutlinedTextField(meaning, { meaning = it }, label = { Text("\"$w\" anlamı (isteğe bağlı)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        Button(onClick = {
            val line = listOf(l1, l2).firstOrNull { w in it } ?: l1
            val ok = DualSubs.saveWord(ctx, w, meaning.trim(), line)
            a.toast(if (ok) "\"$w\" Nüsha kelime listesine eklendi" else "\"$w\" Kadraj'a kaydedildi (Nüsha bulunamadı)")
            pick = null
        }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Icon(Icons.Filled.BookmarkAdd, null); Spacer(Modifier.width(6.dp)); Text("Kaydet") }
    }
}

/** Altyazı görünümünün canlı önizlemesi. */
@Composable
fun SubPreview(a: PlayerActivity) {
    val ui = a.ui
    @Suppress("UNUSED_VARIABLE") val v = ui.subStyleVer
    val fg = Color(SUB_COLORS.getOrElse(Prefs.subColor) { SUB_COLORS[0] }.first)
    val bg = when (Prefs.subBg) { 0 -> Color.Transparent; 1 -> Color(0x99000000); else -> Color.Black }
    val shadow = when (Prefs.subEdge) {
        0, 1 -> if (Prefs.subBg == 0 || Prefs.subEdge == 1) androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f) else null
        2 -> androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(4f, 4f), 4f)
        else -> null
    }
    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(0xFF3A4A5C), Color(0xFF1B2430), Color(0xFF0E1218))))) {
        ui.thumb?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.7f) }
        Text("Önizleme: altyazı böyle görünecek", color = fg, fontWeight = FontWeight.Bold, fontSize = (15 * Prefs.subScale).sp, textAlign = TextAlign.Center,
            style = LocalTextStyle.current.copy(shadow = shadow),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = (10 + Prefs.subLift * 2).dp).background(bg).padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
fun SubExtraStyle(a: PlayerActivity) {
    var edge by remember { mutableIntStateOf(Prefs.subEdge) }
    Text("Kenar", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Otomatik", "Dış çizgi", "Gölge", "Yok").forEachIndexed { i, n -> FilterChip(edge == i, { edge = i; Prefs.subEdge = i; a.applySubStyle() }, label = { Text(n) }) }
    }
    var lift by remember { mutableIntStateOf(Prefs.subLift) }
    Text("Konum: alttan ${lift * 4} dp yukarıda", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    Slider(lift.toFloat(), { lift = it.toInt(); Prefs.subLift = lift; a.applySubStyle() }, valueRange = 0f..30f, steps = 29)
}

// ---------------- Sahne algılama ----------------

object Scenes {
    private fun hist(b: Bitmap): FloatArray {
        val h = FloatArray(64); val w = b.width; val ht = b.height
        val px = IntArray(w * ht); b.getPixels(px, 0, w, 0, 0, w, ht)
        px.forEach { c -> h[((c shr 22) and 3) * 16 + ((c shr 14) and 3) * 4 + ((c shr 6) and 3)] += 1f }
        val n = px.size.toFloat().coerceAtLeast(1f); for (i in h.indices) h[i] /= n
        return h
    }

    /** Videoyu 48 noktadan örnekler; renk dağılımı en çok değişen yerleri sahne başı sayar. */
    suspend fun detect(a: PlayerActivity, k: String, dur: Long, want: Int = 12): List<Long> {
        val n = 48
        val ts = (0 until n).map { dur * (it * 2 + 1) / (n * 2) }
        val hs = ts.map { t -> withContext(a.serial) { a.frameAt(k, t, 64, 36) }?.let { hist(it) } }
        val d = (1 until n).map { i ->
            val p = hs[i - 1]; val q = hs[i]
            i to if (p == null || q == null) 0f else p.indices.sumOf { kotlin.math.abs(p[it] - q[it]).toDouble() }.toFloat()
        }
        val picks = d.sortedByDescending { it.second }.filter { it.second > 0.25f }.take(want - 1).map { it.first }.sorted()
        return (listOf(0L) + picks.map { ts[it] }).distinct()
    }
}

// ---------------- Yılın Kadrajı ----------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YearScreen(vm: LibVM, back: () -> Unit) {
    val year = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val data = remember(ListenLog.ver) {
        val cal = Calendar.getInstance()
        val l = ListenLog.all().filter { cal.timeInMillis = it.at; cal.get(Calendar.YEAR) == year }
        val songs = l.filter { !it.video }; val vids = l.filter { it.video }
        var total = 0L; var music = 0L; var video = 0L; var lesson = 0L
        val months = LongArray(12)
        Prefs.sp.all.forEach { (k, v) ->
            if (v !is Long) return@forEach
            when {
                k.startsWith("st:$year") -> { total += v; k.substring(7, 9).toIntOrNull()?.let { m -> if (m in 1..12) months[m - 1] += v } }
                k.startsWith("stm:$year") -> music += v
                k.startsWith("stv:$year") -> video += v
                k.startsWith("stl:$year") -> lesson += v
            }
        }
        YearData(total, music, video, lesson, months,
            songs.groupBy { it.key }.map { (_, g) -> g.first() to g.size }.sortedByDescending { it.second }.take(5),
            songs.filter { it.artist.isNotBlank() && it.artist != "<unknown>" }.groupBy { it.artist }.map { (a, g) -> a to g.size }.sortedByDescending { it.second }.take(5),
            vids.groupBy { it.key }.map { (_, g) -> g.first() to g.size }.sortedByDescending { it.second }.take(5),
            songs.size, vids.size)
    }
    val months = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
    fun h(ms: Long) = if (ms >= 3_600_000) "${ms / 3_600_000} saat ${(ms / 60_000) % 60} dk" else "${ms / 60_000} dk"
    val pages: List<@Composable () -> Unit> = listOf(
        { YearCard("$year", "Yılın Kadrajı", "Bu yıl Kadraj'la ${h(data.total)} geçirdin.\n${data.plays} şarkı çaldın, ${data.views} video açtın.") },
        { YearCard("${data.music / 3_600_000}", "saat müzik", "Videoya ${h(data.video - data.lesson.coerceAtMost(data.video))}, derslere ${h(data.lesson)} ayırdın.") },
        { YearList("En çok dinlediğin şarkılar", data.topSongs.map { "${it.first.title}" + (if (it.first.artist.isNotBlank()) " — ${it.first.artist}" else "") to "${it.second} kez" }) },
        { YearList("Sanatçıların", data.topArtists.map { it.first to "${it.second} kez" }) },
        { YearList("En çok izlediklerin", data.topVideos.map { it.first.title to "${it.second} kez" }) },
        {
            val m = data.months.indices.maxByOrNull { data.months[it] } ?: 0
            YearCard(months[m], "en yoğun ayın", if (data.months[m] > 0) "${months[m]} ayında ${h(data.months[m])} izleyip dinledin." else "Henüz yeterli kayıt yok.")
        },
    )
    val state = rememberPagerState { pages.size }
    Page("Yılın Kadrajı", back) {
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(state, Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 24.dp), pageSpacing = 12.dp) { i ->
                Box(Modifier.fillMaxSize().padding(vertical = 16.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(K3.Ink1, Color(0xFF2A3034), Color(0xFF3A4247))))) { pages[i]() }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i -> Box(Modifier.padding(3.dp).size(if (state.currentPage == i) 10.dp else 7.dp).clip(CircleShape).background(if (state.currentPage == i) K3.Pink else Muted.copy(alpha = 0.4f))) }
            }
        }
    }
}

private class YearData(val total: Long, val music: Long, val video: Long, val lesson: Long, val months: LongArray,
    val topSongs: List<Pair<Listen, Int>>, val topArtists: List<Pair<String, Int>>, val topVideos: List<Pair<Listen, Int>>, val plays: Int, val views: Int)

@Composable
private fun YearCard(big: String, label: String, text: String) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(big, fontSize = 64.sp, fontWeight = FontWeight.Black, fontFamily = K3.Inter, color = K3.Paper, textAlign = TextAlign.Center, lineHeight = 66.sp)
        Text(label, fontSize = 20.sp, color = K3.Violet, fontWeight = FontWeight.Bold, fontFamily = K3.Inter)
        Text(text, fontSize = 16.sp, color = K3.Paper.copy(alpha = 0.85f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp), lineHeight = 23.sp)
    }
}

@Composable
private fun YearList(title: String, rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = K3.Inter, color = K3.Paper, modifier = Modifier.padding(bottom = 16.dp))
        if (rows.isEmpty()) Text("Bu yıl henüz kayıt yok.", color = K3.Paper.copy(alpha = 0.7f))
        rows.forEachIndexed { i, (a, b) ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", fontSize = 28.sp, fontWeight = FontWeight.Black, color = if (i == 0) K3.Pink else K3.Violet, modifier = Modifier.width(40.dp))
                Column(Modifier.weight(1f)) {
                    Text(a, color = K3.Paper, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(b, color = K3.Paper.copy(alpha = 0.6f), fontSize = 12.sp)
                }
            }
        }
    }
}

// ---------------- Kadraj 3.0 ayarları ----------------

@Composable
fun K3Settings(vm: LibVM, back: () -> Unit) {
    val ctx = LocalContext.current
    var ver by remember { mutableIntStateOf(0) }
    Page("Ekosistem ve kurallar", back) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 30.dp)) {
            @Suppress("UNUSED_VARIABLE") val v = ver
            Group("Kasa ekosistemi") {
                SetSwitch("Ekosistem teması", if (kasa.sdk.KasaSdk.kasaInstalled(ctx)) "Kasa'daki vurgu rengini kullan" else "Kasa kurulu değil", K3.ecoTheme) {
                    K3.ecoTheme = it; ver++
                    if (!it) ThemeState.eco = null else (ctx.applicationContext as? android.app.Application)?.let { a -> K3.initKasa(a) }
                }
            }
            Group("Rota odak müziği") {
                SetSwitch("Odak başlayınca çal", "Rota'da odak oturumu başlayınca seçtiğin liste karışık çalar, bitince durur", K3.focusAuto) { K3.focusAuto = it; ver++ }
                val lists = remember { Playlists.music() }
                Text("Odak listesi", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(lists.none { it.id == K3.focusList }, { K3.focusList = 0L; ver++ }, label = { Text("Tüm müzikler") })
                    lists.forEach { p -> FilterChip(K3.focusList == p.id, { K3.focusList = p.id; ver++ }, label = { Text("${p.name} (${p.items.size})") }) }
                }
            }
            Group("Ekolayzer") {
                SetSwitch("Cihaza göre ekolayzer", "Her kulaklık/hoparlör kendi ayarını hatırlar · şu an: ${DeviceEq.currentName}", K3.devEq) { K3.devEq = it; if (it) DeviceEq.save(); ver++ }
            }
            Group("Seyir izleme istatistiği") {
                Text("Adında bu kelimeler geçen videolar Seyir'de \"ders\" sayılır, gerisi \"eğlence\".", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                var lw by remember { mutableStateOf(K3.lessonWords) }
                OutlinedTextField(lw, { lw = it; K3.lessonWords = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), label = { Text("Ders kelimeleri (virgülle)") })
                val (f, l) = remember { K3.watch(System.currentTimeMillis() / 86_400_000L) }
                Text("Bugün: $f dk eğlence · $l dk ders", color = Accent, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
            }
            Group("İndirme kuralları (takip edilen listeler)") {
                var ex by remember { mutableStateOf(K3.ruleExclude) }
                var inc by remember { mutableStateOf(K3.ruleInclude) }
                var mx by remember { mutableStateOf(if (K3.ruleMaxMin > 0) "${K3.ruleMaxMin}" else "") }
                var mn by remember { mutableStateOf(if (K3.ruleMinMin > 0) "${K3.ruleMinMin}" else "") }
                OutlinedTextField(inc, { inc = it; K3.ruleInclude = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), label = { Text("Başlıkta geçmeli (virgülle, boş = hepsi)") })
                OutlinedTextField(ex, { ex = it; K3.ruleExclude = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), label = { Text("Başlıkta geçmemeli (ör. shorts, canlı)") })
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(mn, { s -> mn = s.filter { it.isDigit() }.take(4); K3.ruleMinMin = mn.toIntOrNull() ?: 0 }, Modifier.weight(1f), label = { Text("En az dk") }, singleLine = true)
                    OutlinedTextField(mx, { s -> mx = s.filter { it.isDigit() }.take(4); K3.ruleMaxMin = mx.toIntOrNull() ?: 0 }, Modifier.weight(1f), label = { Text("En çok dk") }, singleLine = true)
                }
                Spacer(Modifier.height(10.dp))
            }
            Group("Dizi ve film bilgisi (isteğe bağlı)") {
                Text("TMDB API anahtarı girersen dizi/film afişi ve özeti gösterilir. Boş bırakırsan internete hiç çıkılmaz.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                var key by remember { mutableStateOf(K3.tmdbKey) }
                OutlinedTextField(key, { key = it.trim(); K3.tmdbKey = key }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 12.dp), label = { Text("TMDB API anahtarı") }, singleLine = true)
            }
            val saved = remember { runCatching { JSONArray(Prefs.sp.getString("k3Words", "[]")).length() }.getOrDefault(0) }
            if (saved > 0) Group("Altyazıdan kaydedilen kelimeler") {
                Text("$saved kelime Nüsha kurulu olmadığı için Kadraj'da bekliyor.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                TextButton(onClick = {
                    val a = JSONArray(Prefs.sp.getString("k3Words", "[]")); var n = 0
                    val left = JSONArray()
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); if (DualSubs.saveWordDirect(ctx, o.getString("w"), o.optString("m"), o.optString("c"))) n++ else left.put(o) }
                    Prefs.sp.edit().putString("k3Words", left.toString()).apply()
                    toast(ctx, if (n > 0) "$n kelime Nüsha'ya aktarıldı" else "Nüsha bulunamadı")
                }, modifier = Modifier.padding(start = 6.dp)) { Text("Nüsha'ya aktar") }
            }
        }
    }
}

fun DualSubs.saveWordDirect(c: Context, word: String, meaning: String, line: String): Boolean = try {
    c.contentResolver.insert(Uri.parse("content://com.nusha.okuyucu.words"), ContentValues().apply {
        put("word", word); put("meaning", meaning); put("source", "Kadraj"); put("context", line)
    }) != null
} catch (_: Exception) { false }
