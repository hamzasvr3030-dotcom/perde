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
return JSON.stringify(s.slice(0,60));})()"""

    private val AUDIO = Regex("\\.(mp3|m4a|aac|ogg|opus|wav|flac)(\\?|#|$)", RegexOption.IGNORE_CASE)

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
        c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 15000; c.instanceFollowRedirects = true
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

/** İndir düğmesinin açtığı pencere: videoları bulur, boyutlarını hesaplar, seçtiklerini indirir. */
@Composable
fun MediaPickSheet(a: BrowserActivity, page: String, title: String, captured: List<String>, onInspect: () -> Unit, onDismiss: () -> Unit) {
    var items by remember { mutableStateOf<List<Found>?>(null) }
    val picked = remember { mutableStateListOf<String>() }
    LaunchedEffect(Unit) {
        val web = a.web
        val dom = web?.let { MediaProbe.collect(it) } ?: emptyList()
        val ua = web?.settings?.userAgentString ?: ""
        val res = MediaProbe.analyze(captured + dom, page, ua)
        items = res
        res.firstOrNull { !it.audio }?.let { picked.add(it.url) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("İndirilecekleri seç", fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(title.ifEmpty { page }, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (Web.isPage(page) && "google." !in page) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(Surf2).clickable { onInspect() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.TravelExplore, null, tint = Accent)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Sitenin tüm kalitelerini incele", fontWeight = FontWeight.SemiBold)
                        Text("YouTube, Instagram, TikTok vb. için kalite ve boyut listesi", color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
            }
            val list = items
            when {
                list == null -> Row(Modifier.padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Accent)
                    Text("Sayfadaki videolar aranıyor, boyutlar hesaplanıyor…", color = Muted, modifier = Modifier.padding(start = 12.dp))
                }
                list.isEmpty() -> Text("Bu sayfada indirilebilir video bulunamadı. Videoyu bir kez oynatıp tekrar dene ya da yukarıdan siteyi incele.",
                    color = Muted, modifier = Modifier.padding(vertical = 16.dp))
                else -> {
                    Text("Bulunanlar (${list.size})", color = Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                    list.forEach { f ->
                        val on = f.url in picked
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Accent.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { if (on) picked.remove(f.url) else picked.add(f.url) }.padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { if (on) picked.remove(f.url) else picked.add(f.url) }, colors = CheckboxDefaults.colors(checkedColor = Accent))
                            Icon(if (f.audio) Icons.Filled.MusicNote else Icons.Filled.Movie, null, tint = Muted, modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(f.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sizeTxt(f.size), color = if (f.size > 0) Accent else Muted, fontSize = 12.sp)
                            }
                            IconButton(onClick = {
                                Uri.parse(f.url).host?.let { h -> Web.headers[h] = mapOf("Referer" to page, "User-Agent" to (a.web?.settings?.userAgentString ?: "")) }
                                PlayerActivity.openKeys(a, listOf(f.url), listOf(title.ifEmpty { f.label }), 0)
                            }) { Icon(Icons.Filled.PlayArrow, "Oynat", tint = Accent) }
                        }
                    }
                    val sel = list.filter { it.url in picked }
                    val total = sel.sumOf { it.size }
                    Button(onClick = {
                        sel.forEach { f -> Uri.parse(f.url).host?.let { h -> Web.headers[h] = mapOf("Referer" to page, "User-Agent" to (a.web?.settings?.userAgentString ?: "")) } }
                        Cookies.save(a)
                        Dl.addSingles(a, sel.mapIndexed { i, f -> Triple(f.url, title.ifEmpty { f.label } + if (sel.size > 1) " (${i + 1})" else "", null) },
                            DlOpts.defaults(sel.all { it.audio }))
                        toast(a, "${sel.size} indirme başladı"); onDismiss()
                    }, enabled = sel.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Icon(Icons.Filled.Download, null); Spacer(Modifier.width(8.dp))
                        Text(if (sel.isEmpty()) "Seçim yap" else "${sel.size} dosyayı indir" + if (total > 0) " · ${sizeTxt(total)}" else "", fontWeight = FontWeight.SemiBold)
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
