package com.perde.oynatici

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/** Arka planda oynatma, kilit ekranı / bildirim kontrolleri ve Android Auto kitaplığı. */
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    private fun build(p: androidx.media3.common.Player): MediaLibrarySession {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return MediaLibrarySession.Builder(this, p, AutoLibrary(this)).setSessionActivity(pi)
            .setBitmapLoader(androidx.media3.session.CacheBitmapLoader(ArtBitmapLoader(this))).build()
    }

    override fun onCreate() {
        super.onCreate()
        session = build(Engine.get(this))
    }

    /** Oynatıcı kapatılıp yeniden açıldıysa oturumu yeni oynatıcıya bağla. */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        val p = Engine.get(this)
        if (session?.player !== p) {
            session?.let { removeSession(it); it.release() }
            session = build(p)
        }
        return session
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = Engine.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}

/**
 * Android Auto (ve diğer medya tarayıcıları) için müzik kitaplığı:
 * Karışık çal · Tüm şarkılar · Favoriler · Son eklenenler · Sanatçılar.
 * Bir şarkı seçilince bulunduğu liste o şarkıdan başlayarak çalınır.
 */
class AutoLibrary(private val ctx: Context) : MediaLibraryService.MediaLibrarySession.Callback {
    private val io = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    private fun songs(): List<Song> = Music.cache.ifEmpty { runCatching { Music.load(ctx) }.getOrDefault(emptyList()) }

    private fun folder(id: String, title: String, sub: String? = null, playable: Boolean = false) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(sub).setIsBrowsable(!playable).setIsPlayable(playable)
            .setMediaType(if (playable) MediaMetadata.MEDIA_TYPE_PLAYLIST else MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

    private fun list(id: String): List<Song> {
        val all = songs()
        return when {
            id == "all" -> all
            id == "fav" -> Favs.all().let { f -> all.filter { it.key in f } }
            id == "new" -> all.sortedByDescending { it.dateAdded }.take(100)
            id.startsWith("ar:") -> id.substring(3).let { a -> all.filter { it.artist == a } }
            else -> emptyList()
        }
    }

    private fun songItem(listId: String, s: Song) = Music.item(s).buildUpon().setMediaId("$listId|${s.key}").build()

    private fun children(parent: String): List<MediaItem> {
        val all = songs()
        return when (parent) {
            ROOT -> listOf(
                folder("shuffle", "Karışık çal", "${all.size} şarkı", playable = true),
                folder("all", "Tüm şarkılar", "${all.size} şarkı"),
                folder("fav", "Favoriler"),
                folder("new", "Son eklenenler"),
                folder("artists", "Sanatçılar"),
            )
            "artists" -> Music.artists(all).take(300).map { folder("ar:${it.name}", it.name, "${it.songs.size} şarkı") }
            else -> list(parent).take(1500).map { songItem(parent, it) }
        }
    }

    override fun onGetLibraryRoot(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        com.google.common.util.concurrent.Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Kadraj"), params))

    override fun onGetChildren(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        io.submit<LibraryResult<ImmutableList<MediaItem>>> {
            val c = children(parentId)
            val from = (page * pageSize).coerceAtMost(c.size); val to = (from + pageSize).coerceAtMost(c.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(if (pageSize > 0 && pageSize < Int.MAX_VALUE) c.subList(from, to) else c), params)
        }

    override fun onGetItem(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
        io.submit<LibraryResult<MediaItem>> {
            val key = mediaId.substringAfter('|')
            songs().firstOrNull { it.key == key }?.let { LibraryResult.ofItem(Music.item(it), null) } ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

    override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        io.submit<MediaSession.MediaItemsWithStartPosition> {
            val one = mediaItems.singleOrNull()
            val id = one?.mediaId ?: ""
            when {
                id == "shuffle" -> {
                    val l = songs().shuffled()
                    MediaSession.MediaItemsWithStartPosition(l.map { Music.item(it) }, 0, 0)
                }
                one != null && '|' in id -> {
                    val (lid, key) = id.substringBefore('|') to id.substringAfter('|')
                    val l = list(lid).ifEmpty { songs() }
                    val i = l.indexOfFirst { it.key == key }.coerceAtLeast(0)
                    MediaSession.MediaItemsWithStartPosition(l.map { Music.item(it) }, i, 0)
                }
                else -> {
                    val all = songs()
                    val items = mediaItems.mapNotNull { m -> val k = m.mediaId.substringAfter('|'); all.firstOrNull { it.key == k }?.let { Music.item(it) } ?: m.takeIf { it.localConfiguration != null } }
                    MediaSession.MediaItemsWithStartPosition(items, startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), startPositionMs)
                }
            }
        }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
        io.submit<MutableList<MediaItem>> {
            val all = songs()
            mediaItems.map { m -> val k = m.mediaId.substringAfter('|'); all.firstOrNull { it.key == k }?.let { Music.item(it) } ?: m }.toMutableList()
        }

    companion object { const val ROOT = "root" }
}

/** Chromecast: Google'ın varsayılan alıcısı kullanılır (ek kurulum gerekmez). */
class PerdeCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder().setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID).build()
    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
