package com.perde.oynatici

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.video.VideoFrameDecoder
import okio.Path.Companion.toOkioPath

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        if (!Prefs.sp.getBoolean("k3style", false)) {   // 3.0: yeni görünüm bir kez seçilir
            Prefs.uiStyle = UiStyle.ALL.lastIndex; Prefs.accent = -1
            Prefs.sp.edit().putBoolean("k3style", true).apply()
        }
        if (!Prefs.sp.getBoolean("k4style", false)) {   // 4.0: film şeridi görünümü bir kez seçilir, Tema'dan değişir
            Prefs.uiStyle = UiStyle.ALL.lastIndex; Prefs.accent = -1; Prefs.amoled = false
            Prefs.sp.edit().putBoolean("k4style", true).apply()
        }
        if (!Prefs.sp.getBoolean("k42style", false)) {   // 4.2: koyu, sakin görünüm bir kez seçilir, Tema'dan değişir
            Prefs.uiStyle = UiStyle.ALL.lastIndex; Prefs.accent = -1; Prefs.amoled = false; Prefs.coverAccent = false
            Prefs.sp.edit().putBoolean("k42style", true).apply()
        }
        ThemeState.load()
        Report.init(this)
        ListenLog.init(this)
        kopru.sync.Kopru.init(this) { listOf(KopruLater, KopruPlays(this), KopruDlCmd, KopruDlJobs(this), KopruYayin) }
        Yayin.app = this
        Fg.init(this)
        Shortcuts.setup(this)
        MediaWatch.start(this)
        Headset.start(this)
        FollowWorker.schedule(this)
        KopruDl.start(this)
        K3.initKasa(this)
        runCatching { DeviceEq.start(this) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()); add(VideoFrameDecoder.Factory()) }
            .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("resimler").toOkioPath()).maxSizeBytes(300L * 1024 * 1024).build() }
            .crossfade(true)
            .build()
}
