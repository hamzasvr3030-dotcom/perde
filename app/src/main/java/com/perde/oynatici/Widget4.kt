package com.perde.oynatici

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.RemoteViews

private const val IMM = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private fun idler(c: Context, k: Class<*>) = runCatching { AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, k)) }.getOrDefault(intArrayOf())

/** Kaldığın video: kaldığın andaki kare, kalan süre ve oynat. */
class DevamWidget : AppWidgetProvider() {
    companion object {
        fun yenile(c: Context) { val id = idler(c, DevamWidget::class.java); if (id.isEmpty()) return; Thread { runCatching { AppWidgetManager.getInstance(c).updateAppWidget(id, kur(c)) } }.start() }
        fun kur(c: Context): RemoteViews = RemoteViews(c.packageName, R.layout.w4_devam).apply {
            val k = Prefs.lastKey; val p = Prefs.pos(k); val d = Prefs.dur(k)
            setTextViewText(R.id.dv_ad, if (k.isEmpty()) "Kadraj" else Prefs.lastTitle.ifEmpty { "Video" })
            setTextViewText(R.id.dv_alt, if (k.isEmpty()) "Bir video aç, burada kalsın" else if (d > p && p > 0) "${((d - p) / 60_000).coerceAtLeast(1)} dk kaldı" else "Baştan izle")
            setProgressBar(R.id.dv_cubuk, 100, if (d > 0) (p * 100 / d).toInt() else 0, false)
            kare(k, p)?.let { setImageViewBitmap(R.id.dv_img, it) } ?: setImageViewResource(R.id.dv_img, R.drawable.w4_afis)
            val ana = PendingIntent.getActivity(c, 51, Intent(c, MainActivity::class.java).putExtra("tab", 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), IMM)
            setOnClickPendingIntent(R.id.dv, ana)
            setOnClickPendingIntent(R.id.dv_oy, if (k.isEmpty()) ana else PendingIntent.getActivity(c, 52, Intent(c, PlayerActivity::class.java).putStringArrayListExtra(PlayerActivity.EXTRA_LIST, arrayListOf(k)).putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, arrayListOf(Prefs.lastTitle)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), IMM))
        }
        private fun kare(k: String, ms: Long): Bitmap? { if (!k.startsWith("/")) return null; val r = MediaMetadataRetriever(); return try { r.setDataSource(k); val b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null; val o = 640f / maxOf(b.width, b.height); if (o < 1) Bitmap.createScaledBitmap(b, (b.width * o).toInt().coerceAtLeast(1), (b.height * o).toInt().coerceAtLeast(1), true) else b } catch (_: Exception) { null } finally { runCatching { r.release() } } }
    }
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { if (!Prefs.isInit()) Prefs.init(c); val pr = goAsync(); Thread { try { m.updateAppWidget(ids, kur(c)) } catch (_: Exception) { } finally { pr.finish() } }.start() }
}

/** İnen dosyanın yüzdesi. */
class InerWidget : AppWidgetProvider() {
    companion object {
        private var son = ""
        fun yenile(c: Context, zorla: Boolean = false) { val id = idler(c, InerWidget::class.java); if (id.isEmpty()) return; val y = "${yuzde()}-${Dl.activeCount}"; if (y == son && !zorla) return; son = y; runCatching { AppWidgetManager.getInstance(c).updateAppWidget(id, kur(c)) } }
        private fun yuzde(): Int = Dl.jobs.filter { it.state == Job.RUN }.let { if (it.isEmpty()) -1 else (it.map { j -> j.progress }.average() * 100).toInt() }
        private fun halka(o: Float) = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 20f; strokeCap = android.graphics.Paint.Cap.ROUND; color = 0x33FFFFFF }; val r = android.graphics.RectF(16f, 16f, 284f, 284f); c.drawArc(r, 0f, 360f, false, p); if (o > 0) { p.color = 0xFF7FD6E2.toInt(); c.drawArc(r, -90f, 360 * o, false, p) } }
        fun kur(c: Context, y: Int = yuzde(), n: Int = Dl.activeCount): RemoteViews = RemoteViews(c.packageName, R.layout.w4_iner).apply {
            setTextViewText(R.id.wi_ust, if (y >= 0) (if (n > 1) "$n dosya iniyor" else "İniyor") else if (n > 0) "Bekliyor" else "İndirme yok")
            setTextViewText(R.id.wi_yuz, if (y >= 0) "%$y" else if (n > 0) "$n dosya" else "Boş"); setImageViewBitmap(R.id.wi_halka, halka(y / 100f))
            setOnClickPendingIntent(R.id.wi, PendingIntent.getActivity(c, 53, Intent(c, MainActivity::class.java).putExtra("openDownloads", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), IMM))
        }
    }
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = m.updateAppWidget(ids, kur(c))
}

/** Panodaki bağlantıyı indirmeye verir. */
class BagWidget : AppWidgetProvider() {
    companion object { fun kur(c: Context) = RemoteViews(c.packageName, R.layout.w4_bag).apply { setOnClickPendingIntent(R.id.wb, PendingIntent.getActivity(c, 54, Intent(c, MainActivity::class.java).putExtra("fromClipTile", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), IMM)) } }
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = m.updateAppWidget(ids, kur(c))
}
