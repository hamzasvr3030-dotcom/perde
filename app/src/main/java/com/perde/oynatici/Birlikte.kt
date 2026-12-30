package com.perde.oynatici

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// ============================ Birlikte izle ============================
/** Oda kodundan üretilen kanal adı ve şifreleme anahtarı. Aracı sunucu ne kodu ne de içeriği görür. */
class OdaKilidi(kod: String) {
    private val ham = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(sade(kod).toCharArray(), "kadraj-birlikte-1".toByteArray(), 60_000, 384)).encoded
    val kanal = "kdr" + ham.copyOfRange(32, 48).joinToString("") { "%02x".format(it) }
    private val anahtar = SecretKeySpec(ham.copyOf(32), "AES")

    fun kapat(m: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, anahtar, GCMParameterSpec(128, iv)) }
        return Base64.encodeToString(iv + c.doFinal(m.toByteArray()), Base64.NO_WRAP)
    }

    fun ac(m: String): String? = runCatching {
        val b = Base64.decode(m, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, anahtar, GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()

    companion object {
        private const val HARF = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        fun yeni(): String { val r = SecureRandom(); return (1..8).map { HARF[r.nextInt(HARF.length)] }.joinToString("") }
        fun sade(k: String) = k.uppercase(java.util.Locale.ROOT).filter { it in HARF }
        fun goster(k: String) = sade(k).chunked(4).joinToString("-")
    }
}

/** Odadaki film ve onun o anki hâli. [t]: odayı kuranın saatine göre gönderilme anı. */
data class OdaDurumu(val baslik: String, val sure: Long, val link: String, val pos: Long, val oynuyor: Boolean, val hiz: Float, val t: Long) {
    /** Mesaj yoldayken film ilerledi: şu an olması gereken yer. */
    fun hedef(simdi: Long): Long { val x = pos + if (oynuyor) ((simdi - t).coerceIn(0, 60_000) * hiz).toLong() else 0L; return if (sure > 0) x.coerceIn(0, sure) else x.coerceAtLeast(0) }
    fun yaz(o: JSONObject) = o.put("b", baslik.take(300)).put("s", sure).put("l", link).put("p", pos).put("o", oynuyor).put("h", hiz.toDouble()).put("t", t)
    companion object {
        fun oku(o: JSONObject) = OdaDurumu(o.optString("b"), o.optLong("s"), o.optString("l").takeIf { it.startsWith("https://") || it.startsWith("http://") }.orEmpty(),
            o.optLong("p"), o.optBoolean("o"), o.optDouble("h", 1.0).toFloat().coerceIn(.25f, 4f), o.optLong("t"))
    }
}

object Birlikte {
    var kod by mutableStateOf("")
    var kuran by mutableStateOf(false)
    var bagli by mutableStateOf(false)
    var hata by mutableStateOf<String?>(null)
    var film by mutableStateOf<OdaDurumu?>(null)
    var haber by mutableStateOf<String?>(null)
    val kisiler = mutableStateListOf<String>()
    val acik get() = kod.isNotEmpty()

    private val main = Handler(Looper.getMainLooper())
    private var gonderici = Executors.newSingleThreadExecutor()
    private val ben = OdaKilidi.yeni()
    @Volatile private var kilit: OdaKilidi? = null
    @Volatile private var tur = 0
    /** Hepsi aynı anda dinlenir; biri dolarsa ya da çökerse mesaj sıradakinden gider. */
    private val SUNUCU = listOf("https://ntfy.sh", "https://ntfy.envs.net", "https://ntfy.adminforge.de")
    private val akis = arrayOfNulls<HttpURLConnection>(SUNUCU.size)
    private val canli = java.util.Collections.synchronizedSet(mutableSetOf<Int>())
    @Volatile private var yol = 0
    private var fark = 0L                 // odayı kuranın saati − bu telefonun saati
    private var anahtar: String? = null   // odada izlenen öğe
    private var bagliOynatici: Player? = null
    private var sus = 0L
    private var bekleyen: OdaDurumu? = null
    private var sonNabiz = 0L
    private var deneme = 0

    /** Saat farkı: istek a anında çıktı, cevap b anında (karşı saat) yazıldı, c anında geldi. */
    fun saatFarki(a: Long, b: Long, c: Long) = b - (a + c) / 2

    /** Arkadaşın filmini bu telefondaki videolarda arar: önce aynı ad, sonra aynı süre. */
    fun eslesen(l: List<Video>, d: OdaDurumu): Video? {
        fun n(s: String) = s.lowercase(java.util.Locale.ROOT).substringBeforeLast(".mp4").substringBeforeLast(".mkv").filter { it.isLetterOrDigit() }
        val ayni = l.filter { d.sure <= 0 || kotlin.math.abs(it.duration - d.sure) <= 2000 }
        return ayni.firstOrNull { n(it.title) == n(d.baslik) } ?: ayni.singleOrNull().takeIf { d.sure > 0 }
    }

    fun kur(): Boolean {
        val p = Engine.player ?: return false
        val k = p.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() } ?: return false
        basla(OdaKilidi.yeni(), true); anahtar = k; film = simdiki(); return true
    }

    fun katil(k: String): Boolean {
        if (OdaKilidi.sade(k).length != 8) { hata = "Oda kodu 8 harf ve rakamdan oluşur"; return false }
        basla(OdaKilidi.sade(k), false); return true
    }

    private fun basla(k: String, kurucu: Boolean) {
        ayril(false)
        kod = k; kuran = kurucu; hata = null; film = null; fark = 0; anahtar = null; bekleyen = null; sus = 0; sonNabiz = 0; kisiler.clear()
        val no = ++tur
        Thread({
            val kl = OdaKilidi(k)
            if (no == tur) { kilit = kl; SUNUCU.indices.forEach { i -> Thread({ dinle(kl, i, no) }, "birlikte$i").apply { isDaemon = true }.start() } }
        }, "birlikte").start()
        main.removeCallbacks(tik); main.post(tik)
    }

    fun ayril(duyur: Boolean = true) {
        if (duyur && acik) yolla(JSONObject().put("k", "ayrildi"))
        tur++; bagli = false; kod = ""; kuran = false; film = null; anahtar = null; bekleyen = null; sus = 0; sonNabiz = 0; kisiler.clear()
        bagliOynatici?.removeListener(dinleyici); bagliOynatici = null
        main.removeCallbacks(tik); main.removeCallbacks(duyuru)
        val eski = akis.toList(); akis.fill(null); canli.clear(); yol = 0; Thread { eski.forEach { a -> runCatching { a?.disconnect() } } }.start()
    }

    // ---- ağ ----
    private fun dinle(kl: OdaKilidi, i: Int, no: Int) {
        while (no == tur) {
            try {
                val c = URL("${SUNUCU[i]}/${kl.kanal}/json").openConnection() as HttpURLConnection
                c.connectTimeout = 15_000; c.readTimeout = 100_000; akis[i] = c
                if (c.responseCode == 429) throw IllegalStateException("429")
                c.inputStream.bufferedReader().use { r ->
                    while (no == tur) {
                        val s = r.readLine() ?: break
                        val o = runCatching { JSONObject(s) }.getOrNull() ?: continue
                        when (o.optString("event")) {
                            "open" -> main.post { if (no == tur) { val ilk = canli.isEmpty(); canli += i; bagli = true; hata = null; if (ilk && !kuran) selam() } }
                            "message" -> kl.ac(o.optString("message"))?.let { m -> val geldi = System.currentTimeMillis(); main.post { if (no == tur) runCatching { al(JSONObject(m), geldi) } } }
                        }
                    }
                }
            } catch (_: Exception) { }
            main.post { if (no == tur) { canli -= i; if (canli.isEmpty()) { bagli = false; hata = "Bağlantı koptu, yeniden deneniyor" } } }
            if (no == tur) try { Thread.sleep(5000) } catch (_: InterruptedException) { }
        }
    }

    private fun yolla(o: JSONObject) {
        val no = tur; o.put("i", ben)
        val kl = kilit ?: return
        gonderici.execute {
            val m = kl.kapat(o.toString()).toByteArray()
            repeat(SUNUCU.size) {
                val s = yol % SUNUCU.size
                val tamam = (no != tur || s in canli) && runCatching {
                    val c = URL("${SUNUCU[s]}/${kl.kanal}").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8_000; c.readTimeout = 8_000
                    c.setRequestProperty("Cache", "no"); c.setRequestProperty("Firebase", "no")
                    c.outputStream.use { it.write(m) }
                    val r = c.responseCode; c.disconnect(); r == 200
                }.getOrDefault(false)
                if (tamam) { main.post { if (no == tur) hata = null }; return@execute }
                yol = s + 1
            }
            main.post { if (no == tur) hata = "Gönderilemedi, internetini kontrol et" }
        }
    }

    private fun selam() = yolla(JSONObject().put("k", "selam").put("a", System.currentTimeMillis()))
    private fun yayDurum(ne: String = "durum", ek: JSONObject = JSONObject()) { val d = simdiki() ?: film ?: return; if (kuran) film = d; yolla(d.yaz(ek.put("k", ne))) }

    private fun al(o: JSONObject, geldi: Long) {
        val kim = o.optString("i"); if (kim == ben || kim.isEmpty()) return
        val ne = o.optString("k")
        if (ne == "ayrildi") { kisiler.remove(kim); haber = "Arkadaşın odadan ayrıldı"; return }
        if (kim !in kisiler) { kisiler += kim; haber = "Arkadaşın odada" }
        when (ne) {
            "selam" -> if (kuran) yayDurum("cevap", JSONObject().put("kime", kim).put("a", o.optLong("a")).put("c", System.currentTimeMillis()))
            "cevap", "durum" -> {
                if (ne == "cevap" && o.optString("kime") == ben) fark = saatFarki(o.optLong("a"), o.optLong("c"), geldi)
                if (ne == "cevap" && o.optString("kime") != ben) return
                val d = OdaDurumu.oku(o)
                val eski = film
                if (!kuran && eski != null && anahtar != null && !ayniFilm(eski, d)) { anahtar = null; haber = "Arkadaşın başka bir filme geçti" }
                film = d; uygula(d)
                if (ne == "durum" && eski != null && eski.oynuyor != d.oynuyor) haber = if (d.oynuyor) "Arkadaşın devam ettirdi" else "Arkadaşın durdurdu"
            }
        }
    }

    private fun ayniFilm(a: OdaDurumu, b: OdaDurumu) = a.baslik == b.baslik && (a.sure <= 0 || b.sure <= 0 || kotlin.math.abs(a.sure - b.sure) < 3000)

    // ---- oynatıcı ----
    private val dinleyici = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = degisti()
        override fun onPlaybackParametersChanged(p: PlaybackParameters) = degisti()
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK) degisti() }
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            val k = item?.mediaId.orEmpty()
            if (!acik || anahtar == null || k.isEmpty() || k == anahtar) return
            if (kuran && !isAudioName(k)) { anahtar = k; degisti() } else { haber = "Birlikte izleme kapandı"; ayril() }
        }
    }
    private val duyuru = Runnable { if (acik && anahtar != null) yayDurum() }
    /** Üst üste sarmalarda tek mesaj gitsin diye biraz beklenir. */
    private fun degisti() { if (!acik || anahtar == null || SystemClock.elapsedRealtime() < sus) return; main.removeCallbacks(duyuru); main.postDelayed(duyuru, 350) }

    private fun simdiki(): OdaDurumu? {
        val p = Engine.player ?: return null
        val it = p.currentMediaItem ?: return null
        if (anahtar != null && it.mediaId != anahtar) return null
        val d = p.duration.takeIf { x -> x > 0 && x != C.TIME_UNSET } ?: film?.sure ?: 0
        return OdaDurumu(it.mediaMetadata.title?.toString().orEmpty(), d, it.mediaId.takeIf { k -> k.startsWith("http") }.orEmpty(), p.currentPosition.coerceAtLeast(0),
            p.playWhenReady && p.playbackState != Player.STATE_ENDED, p.playbackParameters.speed, System.currentTimeMillis() + fark)
    }

    /** Bu telefonda odanın filmi açıldı. */
    fun filmAcildi(k: String) { anahtar = k; bekleyen = film; if (bagli && !kuran) selam() }

    private fun uygula(d: OdaDurumu) {
        val p = Engine.player
        if (p == null || anahtar == null || p.currentMediaItem?.mediaId != anahtar || p.duration <= 0) { bekleyen = d; return }
        bekleyen = null
        sus = SystemClock.elapsedRealtime() + 900
        val h = d.hedef(System.currentTimeMillis() + fark)
        if (kotlin.math.abs(p.currentPosition - h) > if (d.oynuyor == p.playWhenReady) 1200 else 500) { p.setSeekParameters(SeekParameters.EXACT); p.seekTo(h); p.setSeekParameters(Engine.FAST_SEEK) }
        if (p.playbackParameters.speed != d.hiz) p.setPlaybackSpeed(d.hiz)
        p.playWhenReady = d.oynuyor
    }

    private val tik = object : Runnable {
        override fun run() {
            if (!acik) return
            val p = Engine.player
            if (p !== bagliOynatici) { bagliOynatici?.removeListener(dinleyici); p?.addListener(dinleyici); val vardi = bagliOynatici != null; bagliOynatici = p
                if (p == null && vardi && anahtar != null) { ayril(); return } }
            // katılan kişide film zaten açıksa eşleştir
            val f = film
            if (!kuran && anahtar == null && f != null && p != null) p.currentMediaItem?.let { m -> if (m.mediaId == f.link && f.link.isNotEmpty() || f.sure > 0 && p.duration > 0 && kotlin.math.abs(p.duration - f.sure) < 2000) filmAcildi(m.mediaId) }
            bekleyen?.let { uygula(it) }
            // cevap gelmediyse yeniden sor, giderek seyrekleşerek
            if (!kuran && bagli && f == null) { if (sonNabiz == 0L) { sonNabiz = SystemClock.elapsedRealtime(); deneme = 0 } else if (SystemClock.elapsedRealtime() - sonNabiz > (if (deneme < 5) 6_000 else 60_000)) { sonNabiz = SystemClock.elapsedRealtime(); deneme++; selam() } }
            // seyrek nabız: iki telefon arasında birikecek kaymayı düzeltir
            if (kuran && bagli && kisiler.isNotEmpty() && p?.isPlaying == true && SystemClock.elapsedRealtime() - sonNabiz > 150_000) { sonNabiz = SystemClock.elapsedRealtime(); yayDurum() }
            main.postDelayed(this, 500)
        }
    }

    fun davet() = "Kadraj'da birlikte izleyelim. Oda kodu: ${OdaKilidi.goster(kod)}"
}

@Composable
fun BirlikteIcerik(oynaticida: Boolean, videolar: List<Video>, ac: (String, String) -> Unit) {
    val ctx = LocalContext.current; val b = Birlikte
    Baslik4("Birlikte izle", boy = 38)
    if (!b.acik) {
        Yz("Biri durdurunca, sarınca ya da hızı değiştirince öbür telefonda da aynısı olur.", 16, Muted)
        Spacer(Modifier.height(16.dp))
        if (oynaticida) Dugme4("Bu filmle oda kur", Modifier.fillMaxWidth()) { if (!b.kur()) toast(ctx, "Önce bir film aç") }
        else Yz("Oda kurmak için filmi aç, araçlardan Birlikte izle'ye dokun.", 15, Muted)
        Spacer(Modifier.height(20.dp))
        var k by remember { mutableStateOf("") }
        OutlinedTextField(k, { k = it.take(12); b.hata = null }, Modifier.fillMaxWidth(), label = { Text("Arkadaşının oda kodu") }, singleLine = true, isError = b.hata != null,
            supportingText = b.hata?.let { h -> { Text(h) } }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        Spacer(Modifier.height(8.dp))
        Dugme4("Odaya katıl", Modifier.fillMaxWidth(), if (oynaticida) Surf2 else Accent) { b.katil(k) }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Bobin).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Yz("Oda kodu", 14, PanelSoluk); Baslik4(OdaKilidi.goster(b.kod), boy = 44, renk = Fildisi) }
            if (b.kuran) IconButton({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, b.davet()), "Oda kodunu gönder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Icon(Icons.Filled.Share, "Kodu gönder", tint = Color(0xFFE6E8E9)) }
        }
        Spacer(Modifier.height(12.dp))
        Yz(when { b.hata != null -> b.hata!!; !b.bagli -> "Bağlanıyor"; b.kisiler.isEmpty() -> if (b.kuran) "Oda hazır, arkadaşın bekleniyor" else "Oda aranıyor, cevap bekleniyor"; else -> "${b.kisiler.size + 1} kişi izliyor" }, 17, if (b.hata != null) Kotu else Ink, true)
        val f = b.film
        if (f != null) {
            Yz(listOf(f.baslik, fmtDur(f.sure)).filter { it.isNotBlank() }.joinToString(", "), 15, Muted)
            val izliyor = Engine.player?.currentMediaItem?.let { m -> m.mediaId == f.link && f.link.isNotEmpty() || f.sure > 0 && kotlin.math.abs((Engine.player?.duration ?: 0) - f.sure) < 2000 } == true
            if (!b.kuran && !izliyor) {
                val v = remember(videolar, f.baslik, f.sure) { Birlikte.eslesen(videolar, f) }
                Spacer(Modifier.height(12.dp))
                when {
                    v != null -> Dugme4("Filmi aç", Modifier.fillMaxWidth()) { ac(v.key, v.title); b.filmAcildi(v.key) }
                    f.link.isNotEmpty() -> { Yz(f.link, 14, Muted, satir = 2); Spacer(Modifier.height(8.dp)); Dugme4("Bağlantıyı aç", Modifier.fillMaxWidth()) { ac(f.link, f.baslik); b.filmAcildi(f.link) } }
                    else -> Yz("Bu film telefonunda yok. Arkadaşından dosyayı al, sonra yeniden katıl.", 15, Kiremit)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Dugme4("Odadan ayrıl", Modifier.fillMaxWidth(), Surf2) { b.ayril() }
    }
    Spacer(Modifier.height(14.dp))
    Yz("Film gönderilmez, ikinizde de aynı film ya da bağlantı olmalı. Yalnız oynat, durdur ve sar bilgisi şifrelenip herkese açık ücretsiz ntfy sunucularından geçer.", 14, Muted)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BirlikteSayfasi(videolar: List<Video>, kapat: () -> Unit) { val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = kapat, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Surf) {
        Column(Modifier.fillMaxWidth().imePadding().padding(22.dp, 0.dp, 22.dp, 28.dp)) { BirlikteIcerik(false, videolar) { k, t -> PlayerActivity.openKeys(ctx, listOf(k), listOf(t), 0); kapat() } } } }

/** Oynatıcının üstündeki küçük durum etiketi. */
@Composable
fun BirlikteEtiketi(modifier: Modifier, tikla: () -> Unit) = AnimatedVisibility(Birlikte.acik, modifier) {
    val iyi = Birlikte.bagli && Birlikte.hata == null
    Row(Modifier.clip(CircleShape).background(Color(0xE60A0706)).clickable(onClickLabel = "Birlikte izle", onClick = tikla).padding(14.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (iyi) Color(0xFF94BFAB) else Kiremit)); Spacer(Modifier.width(8.dp))
        Yz(if (!iyi) "Bağlanıyor" else if (Birlikte.kisiler.isEmpty()) "Oda ${OdaKilidi.goster(Birlikte.kod)}" else "${Birlikte.kisiler.size + 1} kişi", 14, Color(0xFFE6E8E9), true) } }

// ============================ Uyku ============================
/** Uyku zamanlayıcısıyla duran video, sonraki açılışta 5 dakika geriden başlar. */
object Uyku {
    const val GERI = 5 * 60_000L
    private const val UYANIK = 30 * 60_000L
    /** [oto] dakika ekrana dokunulmazsa sorar, cevap gelmezse durur. 0 = kapalı. */
    var oto by IntP("uykuOto", 0)
    var soru by mutableStateOf(false)
    var sonDokunus = 0L

    fun durdu(key: String?, simdi: Long = System.currentTimeMillis()) { soru = false; if (!key.isNullOrEmpty() && !isAudioName(key)) Prefs.sp.edit().putLong("uyku:$key", simdi).apply() }

    /** Yarım saatten az geçtiyse uyumamış sayılır, yer değişmez. İşaret bir kez kullanılır. */
    fun yer(key: String, pos: Long, simdi: Long = System.currentTimeMillis()): Long {
        val t = Prefs.sp.getLong("uyku:$key", 0); if (t == 0L) return pos
        Prefs.sp.edit().remove("uyku:$key").apply()
        return if (simdi - t < UYANIK) pos else (pos - GERI).coerceAtLeast(0)
    }

    fun dokun() { sonDokunus = SystemClock.elapsedRealtime(); if (soru) { soru = false; Engine.sleepAt = 0; Engine.player?.volume = 1f } }

    /** Oynatıcı döngüsünden çağrılır. */
    fun bak(oynuyor: Boolean) {
        if (oto <= 0 || Engine.audioOnly || sonDokunus == 0L || !oynuyor || soru || Engine.sleepAt > 0) return
        if (SystemClock.elapsedRealtime() - sonDokunus >= oto * 60_000L) { soru = true; Engine.sleepAt = SystemClock.elapsedRealtime() + 60_000 }
    }
}

@Composable
fun UykuSorusu(modifier: Modifier) = AnimatedVisibility(Uyku.soru, modifier) {
    Column(Modifier.padding(24.dp).clip(RoundedCornerShape(12.dp)).background(Bobin).padding(24.dp, 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Baslik4("Uyudun mu?", boy = 40, renk = Color(0xFFE6E8E9)); Yz("Dokunmazsan bir dakika içinde duracak.", 16, PanelSoluk); Spacer(Modifier.height(14.dp)); Dugme4("İzliyorum", renk = Fildisi, yazi = Bobin) { Uyku.dokun() } } }

@Composable
fun UykuOtomatik() { var o by remember { mutableIntStateOf(Uyku.oto) }
    Section("Uyuyunca kendiliğinden dursun")
    Yz("Bu süre boyunca ekrana dokunmazsan sorar, cevap vermezsen sesi kısıp durur.", 14, Muted)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0 to "Kapalı", 20 to "20 dk", 40 to "40 dk", 60 to "60 dk").forEach { (m, a) -> FilterChip(o == m, { o = m; Uyku.oto = m; Uyku.dokun() }, { Text(a) }) } }
    Yz("Uykuda duran video, yarım saatten sonra açılınca 5 dakika geriden başlar.", 14, Muted, modifier = Modifier.padding(top = 8.dp)) }

// ============================ Sahne yakala ============================
object Sahne {
    /** Şu andan geriye [sn] saniyelik aralık. */
    fun aralik(pos: Long, sure: Long, sn: Int): LongRange { val son = if (sure > 0) pos.coerceIn(1000, sure.coerceAtLeast(1000)) else pos.coerceAtLeast(1000); return (son - sn * 1000L).coerceAtLeast(0)..son }

    fun paylas(ctx: Context, f: File, tur: String) = MediaScannerConnection.scanFile(ctx.applicationContext, arrayOf(f.path), arrayOf(tur)) { _, u ->
        Handler(Looper.getMainLooper()).post { if (u == null) toast(ctx, "Kaydedildi ama paylaşma ekranı açılamadı")
            else runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(tur).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Sahneyi paylaş")) } } }
}

@Composable
fun SahneIcerik(yerel: Boolean, pos: Long, sure: Long, klip: (LongRange, Boolean) -> Unit, resim: (Boolean) -> Unit, gif: (LongRange) -> Unit, ince: () -> Unit) {
    var sn by remember { mutableIntStateOf(15) }; var pay by remember { mutableStateOf(false) }; val an = remember { pos }; val ar = Sahne.aralik(an, sure, sn)
    Baslik4("Sahneyi yakala", boy = 38)
    Yz("Az önce geçen sahne, dokunduğun andan geriye doğru kaydedilir.", 15, Muted)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(5, 15, 30, 60).forEach { s -> FilterChip(sn == s, { sn = s }, { Text("$s sn") }) } }
    Yz("${fmtTime(ar.first)} ile ${fmtTime(ar.last)} arası", 17, kalin = true, modifier = Modifier.padding(vertical = 8.dp))
    Row(Modifier.fillMaxWidth().clickable { pay = !pay }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Yz("Kaydedince paylaş", 16, modifier = Modifier.weight(1f)); Switch(pay, { pay = it }) }
    Spacer(Modifier.height(8.dp))
    if (yerel) Dugme4("Klip olarak kaydet", Modifier.fillMaxWidth()) { klip(ar, pay) }
    else Yz("Klip ve GIF yalnız telefondaki videolarda olur. İnternetten oynayanda resim alabilirsin.", 15, Kiremit)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Resim", Modifier.weight(1f), Surf2) { resim(pay) }; if (yerel && sn <= 15) Dugme4("GIF", Modifier.weight(1f), Surf2) { gif(ar) }; if (yerel) Dugme4("Aralığı seç", Modifier.weight(1f), Surf2, tikla = ince) }
}
