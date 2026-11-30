@file:OptIn(ExperimentalMaterial3Api::class)

package com.perde.oynatici

import android.content.Context
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

// ============================ Tarayıcı araçları ============================

/** Google girişi: Google, "wv" işaretli WebView'leri reddeder; işareti olmayan Chrome kimliği kullanılır. */
object BrowserUa {
    fun mobile(ctx: Context): String = android.webkit.WebSettings.getDefaultUserAgent(ctx)
        .replace("; wv", "").replace(Regex("Version/\\d+(\\.\\d+)* "), "")

    fun harden(web: WebView) {
        // Uygulama paket adını içeren X-Requested-With başlığı da girişin reddedilmesine yol açıyor.
        runCatching {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST))
                androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(web.settings, emptySet())
        }
    }

    const val GOOGLE_LOGIN = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fwww.google.com%2F"
}

// ---------------------------- Video bulma ve boyut ----------------------------
data class Found(val url: String, val audio: Boolean, val hls: Boolean, val label: String, val size: Long, val height: Int)

object MediaProbe {
    /** Sayfadaki video/ses kaynaklarını DOM'dan toplayan betik. */
    const val COLLECT_JS = """(function(){var s=[];function add(v){if(v&&typeof v==='string'&&v.indexOf('blob:')!==0&&v.indexOf('data:')!==0&&s.indexOf(v)<0)s.push(v);}
document.querySelectorAll('video,audio,source,track').forEach(function(e){add(e.currentSrc);add(e.src);add(e.getAttribute('data-src'));});
document.querySelectorAll('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[property="og:audio"],meta[name="twitter:player:stream"]').forEach(function(m){add(m.content);});
document.querySelectorAll('a[href]').forEach(function(a){if(/\.(mp4|webm|m4v|mov|mkv|mp3|m4a|aac|ogg|opus|m3u8)(\?|#|$)/i.test(a.href))add(a.href);});
try{performance.getEntriesByType('resource').forEach(function(e){var n=e.name;if(/\.(m3u8|mpd|mp4|webm|m4v|mov|mp3|m4a)([?&#\/]|$)|[?&](mime|type|format)=(video|audio|hls|m3u8)|\/(hls|manifest|playlist)\.(m3u8|mpd)/i.test(n)&&!/\.(ts|m4s)([?#]|$)|googlevideo|doubleclick|\/ads?\//i.test(n))add(n);});}catch(x){}
return JSON.stringify(s.slice(0,60));})()"""

    private val AUDIO = Regex("\\.(mp3|m4a|aac|opus|wav|flac)(\\?|#|$)", RegexOption.IGNORE_CASE)

    suspend fun collect(web: WebView): List<String> = suspendCancellableCoroutine { k ->
        web.post {
            web.evaluateJavascript(COLLECT_JS) { r ->
                val list = runCatching {
                    val txt = JSONArray("[$r]").getString(0)
                    JSONArray(txt).let { a -> (0 until a.length()).map { a.getString(it) } }
                }.getOrDefault(emptyList())
                if (k.isActive) k.resume(list.filter { it.startsWith("http") })
            }
        }
    }

    private fun open(url: String, referer: String, ua: String, method: String = "GET", range: Boolean = false): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 4000; c.readTimeout = 6000; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", ua); if (referer.isNotEmpty()) c.setRequestProperty("Referer", referer)
        CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
        if (range) c.setRequestProperty("Range", "bytes=0-0")
        return c
    }

    /** Doğrudan dosyanın boyutu: önce HEAD, olmazsa 1 baytlık aralık isteğinden toplam. */
    private fun sizeOf(url: String, referer: String, ua: String): Long {
        runCatching {
            val c = open(url, referer, ua, "HEAD")
            val n = c.contentLengthLong; c.disconnect(); if (n > 0) return n
        }
        return runCatching {
            val c = open(url, referer, ua, range = true)
            val total = c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()
                ?: c.contentLengthLong.takeIf { c.responseCode == 200 }
            c.disconnect(); total ?: 0L
        }.getOrDefault(0L)
    }

    private fun text(url: String, referer: String, ua: String): String {
        val c = open(url, referer, ua); return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    private fun duration(playlist: String) = Regex("#EXTINF:([0-9.]+)").findAll(playlist).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }

    /** HLS: ana listede her kalite ayrı satır olur; boyut = bit hızı × süre. */
    private fun hls(url: String, referer: String, ua: String): List<Found> {
        val m = runCatching { text(url, referer, ua) }.getOrNull() ?: return listOf(Found(url, false, true, "Akış (HLS)", 0, 0))
        val base = Uri.parse(url)
        fun abs(u: String) = if (u.startsWith("http")) u else URL(URL(url), u).toString()
        if ("#EXT-X-STREAM-INF" !in m) {
            val d = duration(m)
            return listOf(Found(url, false, true, "Akış (HLS)" + if (d > 0) " · ${dur(d)}" else "", 0, 0))
        }
        val lines = m.lines()
        val out = ArrayList<Found>()
        var dur = -1.0
        for (i in lines.indices) {
            val l = lines[i]
            if (!l.startsWith("#EXT-X-STREAM-INF")) continue
            val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
            val bw = Regex("[^-]BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull()
                ?: Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            val h = Regex("RESOLUTION=\\d+x(\\d+)").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val v = abs(uri.trim())
            if (dur < 0) dur = runCatching { duration(text(v, referer, ua)) }.getOrDefault(0.0)
            out += Found(v, false, true, (if (h > 0) "${h}p" else "${bw / 1000} kbps") + " · HLS", if (dur > 0) (bw * dur / 8).toLong() else 0, h)
        }
        base.hashCode()
        return out.distinctBy { it.label }
    }

    private fun dur(s: Double): String { val t = s.toLong(); return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }

    /** Tek adres: doğrudan dosya → boyut, HLS → her kalite. (IO iş parçacığında çağrılır) */
    fun probe(u: String, referer: String, ua: String): List<Found> = runCatching {
        val clean = u.substringBefore('#')
        if (".m3u8" in clean.lowercase() || "hls" in clean.lowercase() && "m3u8" in clean.lowercase() || isPlaylist(u, referer, ua)) hls(u, referer, ua)
        else {
            val audio = AUDIO.containsMatchIn(clean)
            val name = Uri.parse(u).lastPathSegment ?: "dosya"
            val h = Regex("(\\d{3,4})p").find(u)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            listOf(Found(u, audio, false, (if (h > 0) "${h}p · " else "") + name.take(40), sizeOf(u, referer, ua), h))
        }
    }.getOrDefault(emptyList())

    /** Uzantısız adres: ilk baytları #EXTM3U mu? */
    private fun isPlaylist(u: String, referer: String, ua: String): Boolean {
        if (Regex("\\.(mp4|m4v|webm|mkv|mov|mp3|m4a|aac|ogg|opus)([?#]|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)) return false
        return runCatching {
            val c = open(u, referer, ua); c.setRequestProperty("Range", "bytes=0-63")
            val head = c.inputStream.use { s -> ByteArray(64).let { b -> String(b, 0, s.read(b).coerceAtLeast(0)) } }
            c.disconnect(); head.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("#EXTM3U")
        }.getOrDefault(false)
    }

    // önce sırala, sonra tekilleştir: ana listeden gelen "1080p" satırı, aynı adresin çıplak "Akış" satırını yener
    fun rank(l: List<Found>) = l.filter { it.hls || it.size == 0L || it.size > 50_000 }
        .sortedWith(compareByDescending<Found> { it.height }.thenByDescending { it.size }).distinctBy { it.url }

    suspend fun analyze(urls: List<String>, referer: String, ua: String): List<Found> = withContext(Dispatchers.IO) {
        coroutineScope {
            urls.distinct().take(30).map { u ->
                async {
                    runCatching {
                        val clean = u.substringBefore('#')
                        when {
                            ".m3u8" in clean.lowercase() -> hls(u, referer, ua)
                            else -> {
                                val audio = AUDIO.containsMatchIn(clean)
                                val size = sizeOf(u, referer, ua)
                                val name = Uri.parse(u).lastPathSegment ?: "dosya"
                                val h = Regex("(\\d{3,4})p").find(u)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                                listOf(Found(u, audio, false, (if (h > 0) "${h}p · " else "") + name.take(40), size, h))
                            }
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
                .filter { it.hls || it.size == 0L || it.size > 50_000 }  // küçük parçaları (reklam, önizleme) ele
                .sortedWith(compareByDescending<Found> { it.height }.thenByDescending { it.size })
        }
    }
}

private fun sizeTxt(b: Long): String = when {
    b <= 0 -> "boyut bilinmiyor"
    b >= 1L shl 30 -> "%.2f GB".format(java.util.Locale("tr"), b / 1073741824.0)
    b >= 1L shl 20 -> "%.1f MB".format(java.util.Locale("tr"), b / 1048576.0)
    else -> "%d KB".format(b / 1024)
}

/** Tarayıcıdan gelen indirmelerin sayfa adresi (Referer): site çerez/Referer istemeden 403 vermesin. */
object DlRefs {
    private const val KEY = "dlRefs"
    fun put(url: String, page: String) = runCatching {
        val o = org.json.JSONObject(Prefs.sp.getString(KEY, "{}") ?: "{}")
        o.put(url, page)
        while (o.length() > 200) o.remove(o.keys().next())
        Prefs.sp.edit().putString(KEY, o.toString()).apply()
    }
    fun get(url: String): String? = runCatching { org.json.JSONObject(Prefs.sp.getString(KEY, "{}") ?: "{}").optString(url).ifEmpty { null } }.getOrNull()
}

/** Sayfanın videosu için yt-dlp'nin bulduğu kaliteler ve tahmini boyutları. */
data class Quality(val height: Int, val size: Long, val audio: Boolean = false)

/** Boyutlar İndir'e basılmadan, sayfa yüklenirken / video yakalanırken arka planda hesaplanır. */
object Prefetch {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val files = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<List<Found>>>()
    private val pages = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, kotlinx.coroutines.Deferred<Pair<String, List<Quality>>?>>>()

    fun file(url: String, referer: String, ua: String) = files.getOrPut(url) { scope.async { MediaProbe.probe(url, referer, ua) } }.also {
        if (files.size > 300) files.keys.take(100).forEach { k -> files.remove(k) }
    }

    fun page(ctx: Context, page: String): kotlinx.coroutines.Deferred<Pair<String, List<Quality>>?> {
        val now = System.currentTimeMillis()
        pages[page]?.let { (t, d) ->
            val failed = d.isCompleted && runCatching { d.getCompleted() }.getOrNull() == null
            if (now - t < 15 * 60_000L && !failed) return d
        }
        val app = ctx.applicationContext
        Cookies.save(app, page)
        val d = scope.async { PageQualities.compute(app, page) }
        pages[page] = now to d
        return d
    }
}

object PageQualities {
    suspend fun of(ctx: Context, page: String): Pair<String, List<Quality>>? = kotlinx.coroutines.withTimeoutOrNull(25_000) { Prefetch.page(ctx, page).await() }

    suspend fun compute(ctx: Context, page: String): Pair<String, List<Quality>>? = withContext(Dispatchers.IO) {
        val a = runCatching { Web.analyze(ctx, page) }.getOrNull() as? Web.Analysis.Single ?: return@withContext null
        val info = runCatching { org.json.JSONObject(Web.infoFile(ctx, page).readText()) }.getOrNull()
        val dur = info?.optDouble("duration", 0.0) ?: a.s.durationSec.toDouble()
        val fs = info?.optJSONArray("formats")?.let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } } ?: emptyList()
        fun size(f: org.json.JSONObject): Long {
            val s = f.optLong("filesize", 0).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0)
            if (s > 0) return s
            val tbr = f.optDouble("tbr", 0.0); return if (tbr > 0 && dur > 0) (tbr * 1000 / 8 * dur).toLong() else 0
        }
        val audioOnly = fs.filter { it.optString("vcodec") == "none" && it.optString("acodec", "none") != "none" }
        val bestAudio = audioOnly.maxOfOrNull { size(it) } ?: 0L
        val byH = fs.filter { it.optString("vcodec", "none") != "none" && it.optInt("height") > 0 }.groupBy { it.optInt("height") }
        val qs = byH.map { (h, l) ->
            val merged = l.firstOrNull { it.optString("acodec", "none") != "none" }
            val v = l.maxOfOrNull { size(it) } ?: 0L
            Quality(h, if (merged != null && l.all { it.optString("acodec", "none") != "none" }) v else if (v > 0) v + bestAudio else 0)
        }.filter { it.height >= 144 }.sortedByDescending { it.height }
            .let { l -> l.filter { it.height in setOf(2160, 1440, 1080, 720, 480, 360, 240, 144) }.ifEmpty { l } }
        val list = (if (qs.isEmpty()) listOf(Quality(a.s.height.takeIf { it > 0 } ?: 720, 0)) else qs) + Quality(0, bestAudio, audio = true)
        a.s.title to list
    }
}

/** İndir düğmesinin açtığı pencere: sitenin içinde kaliteyi seç, dokununca indirme hemen başlar. */
@Composable
fun MediaPickSheet(a: BrowserActivity, page: String, title: String, captured: List<String>, onInspect: () -> Unit, onDismiss: () -> Unit) {
    var files by remember { mutableStateOf<List<Found>?>(null) }
    var quals by remember { mutableStateOf<List<Quality>?>(null) }
    var qTitle by remember { mutableStateOf(title) }
    val pageOk = Web.isPage(page) && "google." !in page
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val web = a.web
        val ua = web?.settings?.userAgentString ?: BrowserUa.mobile(a)
        val dom = web?.let { MediaProbe.collect(it) } ?: emptyList()
        val urls = (captured + dom).distinct().take(30)
        if (urls.isEmpty()) { files = emptyList(); return@LaunchedEffect }
        val acc = ArrayList<Found>()
        val jobs = urls.map { Prefetch.file(it, page, ua) }
        jobs.filter { it.isCompleted }.forEach { acc += it.getCompleted() }       // önceden hesaplananlar: anında
        files = MediaProbe.rank(acc)
        val rest = jobs.filter { !it.isCompleted }
        left = rest.size
        kotlinx.coroutines.coroutineScope {
            rest.forEach { d -> launch { acc += d.await(); left--; files = MediaProbe.rank(acc) } }
        }
        files = MediaProbe.rank(acc)
    }
    LaunchedEffect(Unit) {
        if (!pageOk) { quals = emptyList(); return@LaunchedEffect }
        val r = PageQualities.of(a, page)
        if (r != null) qTitle = r.first.ifBlank { title }
        quals = r?.second ?: emptyList()
    }
    fun startPage(q: Quality) {
        Dl.addSingles(a, listOf(Triple(page, qTitle.ifEmpty { title }, null)),
            if (q.audio) DlOpts.defaults(true) else DlOpts.defaults(false).copy(height = q.height))
        toast(a, "İndirme başladı · " + if (q.audio) "yalnızca ses" else "${q.height}p"); onDismiss()
    }
    fun startFile(f: Found) {
        val ua = a.web?.settings?.userAgentString ?: BrowserUa.mobile(a)
        Uri.parse(f.url).host?.let { h -> Web.headers[h] = mapOf("Referer" to page, "User-Agent" to ua) }
        DlRefs.put(f.url, page); Cookies.save(a)
        Dl.addSingles(a, listOf(Triple(f.url, title.ifEmpty { f.label }, null)), DlOpts.defaults(f.audio))
        toast(a, "İndirme başladı · ${f.label.substringBefore(" · ")}"); onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Ne indirilsin?", fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("Birine dokun, indirme hemen başlar", color = Muted, fontSize = 12.sp)

            @Composable
            fun Row1(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Long, onClick: () -> Unit, onPlay: (() -> Unit)? = null) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(Surf2).clickable(onClick = onClick)
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
                    Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sizeTxt(size), color = if (size > 0) Accent else Muted, fontSize = 13.sp)
                    if (onPlay != null) IconButton(onClick = onPlay, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.PlayArrow, "Oynat", tint = Muted) }
                    else Icon(Icons.Filled.Download, null, tint = Muted, modifier = Modifier.padding(start = 8.dp).size(20.dp))
                }
            }

            if (pageOk) {
                Text("Bu sayfanın videosu", color = Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
                val q = quals
                when {
                    q == null -> Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Accent)
                        Text("Kaliteler ve boyutlar hesaplanıyor…", color = Muted, modifier = Modifier.padding(start = 12.dp))
                    }
                    q.isEmpty() -> Text("Bu sayfa için kalite listesi alınamadı; aşağıda sayfada bulunan dosyalar var.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    else -> {
                        Text(qTitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        q.forEach { x ->
                            Row1(if (x.audio) Icons.Filled.MusicNote else Icons.Filled.Movie,
                                if (x.audio) "Yalnızca ses (${DlPrefs.audioFmt.uppercase()})" else if (x.height >= 2160) "4K · 2160p" else "${x.height}p", x.size, { startPage(x) })
                        }
                    }
                }
            }

            val f = files
            Text("Sayfada bulunan dosyalar", color = Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
            when {
                f == null || (f.isEmpty() && left > 0) -> Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Accent)
                    Text("Sayfadaki videolar aranıyor…", color = Muted, modifier = Modifier.padding(start = 12.dp))
                }
                f.isEmpty() && quals?.isNotEmpty() == true -> Text("Video yukarıda: \"Bu sayfanın videosu\" bölümünden kaliteyi seç.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                f.isEmpty() -> Text("Sayfada doğrudan video dosyası bulunamadı. Videoyu bir kez oynatıp tekrar İndir'e bas.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                else -> f.forEach { x ->
                    Row1(if (x.audio) Icons.Filled.MusicNote else Icons.Filled.Movie, x.label, x.size, { startFile(x) }) {
                        Uri.parse(x.url).host?.let { h -> Web.headers[h] = mapOf("Referer" to page, "User-Agent" to (a.web?.settings?.userAgentString ?: "")) }
                        PlayerActivity.openKeys(a, listOf(x.url), listOf(title.ifEmpty { x.label }), 0)
                    }
                }
            }
        }
    }
}

// ---------------------------- Sayfayı PDF olarak kaydet ----------------------------
object PagePdf {
    /** Tembel yüklenen resimleri zorlar, açılır kısımları açar, sayfayı baştan sona kaydırır. */
    private const val PREPARE_JS = """(function(){window.__kdr=0;
try{document.querySelectorAll('details').forEach(function(d){d.open=true;});}catch(e){}
try{document.querySelectorAll('img').forEach(function(i){i.loading='eager';i.decoding='sync';
['data-src','data-lazy-src','data-original','data-url','data-lazy'].forEach(function(a){var v=i.getAttribute(a);if(v&&(!i.getAttribute('src')||i.src.indexOf('data:')===0||i.naturalWidth<2))i.src=v;});
var ss=i.getAttribute('data-srcset');if(ss)i.srcset=ss;});
document.querySelectorAll('source[data-srcset]').forEach(function(s){s.srcset=s.getAttribute('data-srcset');});
document.querySelectorAll('iframe[data-src]').forEach(function(f){if(!f.src)f.src=f.getAttribute('data-src');});}catch(e){}
var rx=/^(devamını (oku|gör)|daha fazla( göster| oku)?|tümünü (göster|gör|oku)|hepsini göster|show more|read more|see more|load more|view more|expand|more)$/i;
try{document.querySelectorAll('button,[role=button],a[href="#"],a[href^="javascript"],summary').forEach(function(b){var t=(b.innerText||'').trim();
if(t.length>0&&t.length<32&&rx.test(t)){try{b.click();}catch(e){}}});}catch(e){}
try{document.querySelectorAll('[aria-expanded="false"]').forEach(function(b){if(b.tagName==='BUTTON'&&/(more|fazla|devam)/i.test(b.innerText||''))try{b.click();}catch(e){}});}catch(e){}
var y=0,stall=0,last=0,n=0;
function H(){return Math.max(document.body?document.body.scrollHeight:0,document.documentElement.scrollHeight);}
function step(){n++;var h=H();y+=Math.max(300,window.innerHeight*0.85);window.scrollTo(0,y);window.__kdr=Math.min(0.95,y/Math.max(h,1));
if(y>=h){if(h===last)stall++;else stall=0;last=h;}
if(stall>=3||n>600){window.scrollTo(0,0);setTimeout(function(){window.__kdr=1;},1200);}else setTimeout(step,y>=h?700:280);}
setTimeout(step,300);})()"""

    suspend fun prepare(web: WebView, progress: (Float) -> Unit) {
        web.post { web.evaluateJavascript(PREPARE_JS, null) }
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 120_000) {
            delay(500)
            val v = suspendCancellableCoroutine<Float> { k -> web.post { web.evaluateJavascript("window.__kdr||0") { r -> if (k.isActive) k.resume(r?.toFloatOrNull() ?: 0f) } } }
            progress(v)
            if (v >= 1f) return
        }
    }

    /** Hazırlanan sayfayı sistemin yazdırma ekranıyla A4 PDF'e kaydettirir. */
    fun print(ctx: Context, web: WebView, title: String) {
        val name = title.ifBlank { "Sayfa" }.replace(Regex("[\\\\/:*?\"<>|]"), " ").take(80)
        val pm = ctx.getSystemService(PrintManager::class.java) ?: return
        pm.print(name, web.createPrintDocumentAdapter(name),
            PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build())
    }
}

// ---------------------------- Desteklenmeyen siteler için video avcısı ----------------------------
/**
 * yt-dlp bir siteyi tanımazsa ("Unsupported URL") sayfa görünmez bir tarayıcıda açılır,
 * videolar sessizce başlatılır ve ağdan geçen video adresleri yakalanır.
 */
object Sniffer {
    private val MEDIA = Regex("\\.(mp4|m4v|webm|mkv|mov|m3u8|mpd|mp3|m4a)(\\?|#|$)", RegexOption.IGNORE_CASE)

    suspend fun sniff(ctx: Context, page: String, waitMs: Long = 12_000): Pair<List<String>, String> = withContext(Dispatchers.Main) {
        val hits = java.util.concurrent.CopyOnWriteArrayList<String>()
        val w = WebView(ctx.applicationContext)
        var title = ""
        try {
            w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
            w.settings.mediaPlaybackRequiresUserGesture = false
            w.settings.userAgentString = BrowserUa.mobile(ctx)
            BrowserUa.harden(w)
            CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
            w.webViewClient = object : android.webkit.WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest): android.webkit.WebResourceResponse? {
                    val u = request.url.toString()
                    if (MEDIA.containsMatchIn(u.substringBefore('#')) && "googlevideo" !in u && u !in hits) hits.add(u)
                    return null
                }
            }
            w.loadUrl(page)
            val t0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - t0 < waitMs) {
                delay(1500)
                w.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){try{v.muted=true;v.play();}catch(e){}});" +
                    "var b=document.querySelector('[class*=play i],[aria-label*=play i],button[title*=play i]');if(b&&!window.__kp){window.__kp=1;try{b.click()}catch(e){}}", null)
                if (hits.isNotEmpty() && System.currentTimeMillis() - t0 > 5000) break
            }
            title = suspendCancellableCoroutine { k -> w.evaluateJavascript("document.title") { r -> if (k.isActive) k.resume(runCatching { JSONArray("[$r]").getString(0) }.getOrDefault("")) } }
            val dom = MediaProbe.collect(w)
            (hits + dom).distinct() to title
        } finally {
            w.stopLoading(); w.destroy()
        }
    }

    /** En iyi video adresi ve sayfa başlığı; bulunamazsa null. */
    suspend fun best(ctx: Context, page: String): Pair<String, String>? {
        val (urls, title) = sniff(ctx, page)
        if (urls.isEmpty()) return null
        val ranked = MediaProbe.analyze(urls, page, BrowserUa.mobile(ctx))
        val pick = ranked.firstOrNull { !it.audio } ?: ranked.firstOrNull() ?: return null
        // HLS ana listesi varsa onu ver: yt-dlp en iyi kaliteyi kendisi seçer
        val master = urls.firstOrNull { ".m3u8" in it && ranked.none { r -> r.url == it } }
        return (master ?: pick.url) to title
    }
}
