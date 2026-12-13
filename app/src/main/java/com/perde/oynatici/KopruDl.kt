package com.perde.oynatici

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kopru.sync.Kopru
import kopru.sync.Kopru.isDeleted
import kopru.sync.Kopru.str
import kopru.sync.Kopru.upd
import kopru.sync.Table
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Köprü üzerinden Claude'dan indirme denetimi.
 *  - kadraj/dl_cmd : Claude'un komutları (indir, duraklat, devam, iptal, one_al). Çekilir, bir kez uygulanır,
 *                    done=1 + sonuç ile geri gönderilir.
 *  - kadraj/dl_jobs: indirme kuyruğunun anlık durumu (yalnızca gönderilir).
 * Uygulama açıkken ya da indirme sürerken ~20 sn'de bir, kapalıyken 15 dk'da bir (WorkManager) eşitlenir.
 */
object KopruDl {
    internal var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** İşlenmiş komutlar (id → sunucuya geri yazılacak satır). */
    internal val handled = LinkedHashMap<String, JSONObject>()
    /** indirme id → onu başlatan Claude komutu. */
    internal val origin = HashMap<String, String>()
    /** indirme id → ilk görülme zamanı. */
    internal val seen = HashMap<String, Long>()
    /** indirme id → (durum imzası, son değişim zamanı). */
    internal val sig = HashMap<String, Pair<String, Long>>()
    private var loaded = false

    fun start(ctx: Context) {
        app = ctx.applicationContext
        load()
        KopruDlWorker.schedule(ctx)
        val c = ctx.applicationContext
        scope.launch {
            var wasActive = false
            while (isActive) {
                val active = Dl.activeCount > 0
                delay(if (active) 20_000 else 30_000)
                val nowActive = Dl.activeCount > 0
                if (nowActive || Fg.visible || wasActive) Kopru.poke(c, 0)
                wasActive = nowActive
            }
        }
    }

    internal fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val o = JSONObject(Prefs.sp.getString("kopru_dl", "{}") ?: "{}")
            o.optJSONObject("h")?.let { h -> h.keys().forEach { handled[it] = h.getJSONObject(it) } }
            o.optJSONObject("o")?.let { h -> h.keys().forEach { origin[it] = h.getString(it) } }
            o.optJSONObject("s")?.let { h -> h.keys().forEach { seen[it] = h.getLong(it) } }
        }
    }

    /** prune: kuyrukta olmayan indirmelerin kayıtları da atılır (yalnızca Dl yüklendikten sonra). */
    internal fun save(prune: Boolean = false) {
        val cut = System.currentTimeMillis() - 7 * 86_400_000L
        handled.entries.removeAll { it.value.optLong("updated") < cut }
        if (prune) { val ids = Dl.jobs.mapTo(HashSet()) { it.id }; origin.keys.retainAll(ids); seen.keys.retainAll(ids); sig.keys.retainAll(ids) }
        val o = JSONObject()
            .put("h", JSONObject().also { j -> handled.forEach { (k, v) -> j.put(k, v) } })
            .put("o", JSONObject().also { j -> origin.forEach { (k, v) -> j.put(k, v) } })
            .put("s", JSONObject().also { j -> seen.forEach { (k, v) -> j.put(k, v) } })
        Prefs.sp.edit().putString("kopru_dl", o.toString()).apply()
    }

    fun stateName(s: Int) = when (s) {
        Job.Q -> "sirada"; Job.RUN -> "indiriliyor"; Job.DONE -> "bitti"; Job.ERR -> "hata"; Job.CANCEL -> "iptal"
        Job.PAUSED -> "duraklatildi"; Job.WAIT -> "wifi_bekliyor"; Job.SKIP -> "zaten_var"; Job.SCHED -> "zamanlandi"; else -> "?"
    }

    /** Komutu uygular; (sonuç metni, indirme id) döner. Ana iş parçacığında çağrılır. */
    internal fun execute(ctx: Context, r: JSONObject): Pair<String, String> {
        Dl.init(ctx)
        val action = r.str("action").orEmpty()
        if (System.currentTimeMillis() - (r.optLong("created").takeIf { it > 0 } ?: r.upd()) > 86_400_000L)
            return "Uygulanmadı: komut 24 saatten eski" to ""
        return when (action) {
            "indir" -> {
                val url = r.str("url").orEmpty()
                if (url.isBlank()) return "Bağlantı boş" to ""
                val audio = r.str("mode") == "ses"
                val q = r.optInt("quality")
                var o = DlOpts.defaults(audio)
                if (q > 0) o = if (audio) o.copy(kbps = q.coerceIn(64, 320)) else o.copy(height = q.coerceIn(144, 2160))
                val title = r.str("title").orEmpty().ifBlank { url }
                Dl.addSingles(ctx, listOf(Triple(url, title, null)), o)
                val job = Dl.jobs.firstOrNull { it.url == url }
                job?.let { origin[it.id] = r.getString("id") }
                notifyStarted(ctx, title)
                (if (job == null) "Kuyruğa eklenemedi" else "Kuyruğa eklendi (${o.label})") to (job?.id ?: "")
            }
            "duraklat", "devam", "iptal", "one_al" -> {
                val target = r.str("target").orEmpty()
                val list = if (target == "hepsi") Dl.jobs.toList() else listOfNotNull(Dl.jobs.firstOrNull { it.id == target })
                if (list.isEmpty()) return "İndirme bulunamadı (silinmiş olabilir)" to target
                var n = 0
                for (j in list) {
                    val live = j.active || j.state == Job.PAUSED
                    val did: Boolean = when (action) {
                        "duraklat" -> { val a = j.active; if (a) Dl.pause(j); a }
                        "devam" -> when (j.state) {
                            Job.SCHED -> { Dl.startNow(j); true }
                            Job.PAUSED, Job.ERR, Job.CANCEL -> { Dl.resume(j); true }
                            else -> false
                        }
                        "iptal" -> { if (live) Dl.cancel(j); live }
                        else -> { if (live) Dl.prioritize(j); live }
                    }
                    if (did) n++
                }
                val verb = mapOf("duraklat" to "duraklatıldı", "devam" to "sürdürüldü", "iptal" to "iptal edildi", "one_al" to "öne alındı")[action]
                (if (n == 0) "Değişiklik yok (indirme zaten bu durumda ya da bitmiş)" else "$n indirme $verb") to (if (target == "hepsi") "" else target)
            }
            else -> "Bilinmeyen komut: $action" to ""
        }
    }

    private fun notifyStarted(c: Context, title: String) {
        if (Fg.visible) { toast(c, "Claude indirme başlattı · $title"); return }
        runCatching {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            DownloadService.channel(nm)
            val open = PendingIntent.getActivity(c, 9, Intent(c, MainActivity::class.java).putExtra("openDownloads", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            val text = if (BgGuard.ok(c)) title else "$title · Pil kısıtlaması açık, arka planda yarıda kalabilir: dokun, uygulamada sürsün"
            nm.notify(("claude" + title).hashCode(), NotificationCompat.Builder(c, "dl").setSmallIcon(R.drawable.ic_download)
                .setContentTitle("Claude indirme başlattı").setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).build())
        }
    }

    /** Durum değiştiyse "updated" yenilenir (yalnızca değişenler gönderilsin). */
    internal fun updatedOf(j: Job, now: Long): Long {
        val s = listOf(j.state, (j.progress * 100).toInt(), j.phase, j.error ?: "", j.file ?: "", j.gotBytes shr 20, j.speed, j.eta, j.title).joinToString("|")
        val cur = sig[j.id]
        if (cur != null && cur.first == s) return cur.second
        sig[j.id] = s to now
        return now
    }
}

/** Claude'un komutları: çekilir, bir kez uygulanır, sonucu geri yazılır. */
object KopruDlCmd : Table {
    override val path = "kadraj/dl_cmd"
    override val pullOnly = true

    override suspend fun local(): List<JSONObject> { KopruDl.load(); return KopruDl.handled.values.toList() }

    override suspend fun apply(rows: List<JSONObject>) {
        KopruDl.load()
        val ctx = KopruDl.app ?: return
        var changed = false
        for (r in rows) {
            val id = r.getString("id")
            if (r.isDeleted() || r.optInt("done") == 1 || KopruDl.handled.containsKey(id)) continue
            val (result, job) = runCatching { KopruDl.execute(ctx, r) }.getOrElse { "Hata: ${it.message?.take(200) ?: it.javaClass.simpleName}" to "" }
            val now = System.currentTimeMillis()
            KopruDl.handled[id] = JSONObject().put("id", id).put("created", r.optLong("created").takeIf { it > 0 } ?: r.upd()).put("updated", now)
                .put("action", r.str("action").orEmpty()).put("target", r.str("target").orEmpty()).put("url", r.str("url").orEmpty())
                .put("title", r.str("title").orEmpty()).put("mode", r.str("mode").orEmpty()).put("quality", r.optInt("quality"))
                .put("done", 1).put("result", result.take(500)).put("job", job).put("source", "kadraj")
            changed = true
        }
        if (changed) KopruDl.save()
    }
}

/** İndirme kuyruğunun durumu (Claude izler). Yalnızca gönderilir. */
class KopruDlJobs(private val ctx: Context) : Table {
    override val path = "kadraj/dl_jobs"
    override val pushOnly = true

    override suspend fun local(): List<JSONObject> {
        Dl.init(ctx); KopruDl.load()
        val now = System.currentTimeMillis()
        val out = Dl.jobs.take(80).map { j ->
            val first = KopruDl.seen.getOrPut(j.id) { now }
            JSONObject().put("id", j.id).put("created", if (j.at > 0) minOf(j.at, first) else first).put("updated", KopruDl.updatedOf(j, now))
                .put("url", j.url.take(2000)).put("title", j.title.take(500)).put("audio", if (j.opts.audio) 1 else 0)
                .put("state", KopruDl.stateName(j.state)).put("phase", j.phase.take(300)).put("progress", (j.progress * 100).toInt().coerceIn(0, 100))
                .put("got_mb", (j.gotBytes shr 20).toInt()).put("total_mb", (j.totalBytes shr 20).toInt())
                .put("speed", j.speed.take(40)).put("eta", j.eta.take(40)).put("error", (j.error ?: "").take(1000)).put("file", (j.file ?: "").take(1000))
                .put("quality", j.opts.label.take(40)).put("grp", j.group?.let { g -> Dl.groups.firstOrNull { it.id == g }?.title } ?: "")
                .put("origin", KopruDl.origin[j.id] ?: "").put("source", "kadraj")
        }
        KopruDl.save(prune = true)
        return out
    }

    override suspend fun apply(rows: List<JSONObject>) {}
}

/** Uygulama kapalıyken 15 dk'da bir Claude'dan gelen indirme komutlarına bakar. */
class KopruDlWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        return try {
            Dl.init(c)
            Kopru.syncNow(c)
            Result.success()
        } catch (e: Exception) { Report.err("Köprü indirme kontrolü", e); Result.success() }
    }

    companion object {
        fun schedule(ctx: Context) = try {
            val req = PeriodicWorkRequestBuilder<KopruDlWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("kopru_dl", ExistingPeriodicWorkPolicy.KEEP, req)
            Unit
        } catch (e: Exception) { Report.err("Köprü indirme zamanlama", e) }
    }
}
