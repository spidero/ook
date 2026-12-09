package pl.biesforge.sluchacz.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.BookProgress
import pl.biesforge.sluchacz.data.Source
import kotlin.coroutines.cancellation.CancellationException

object Books {
    const val EXTRA_BOOK_KEY = "bookKey"

    fun key(sourceId: String, folder: String) = "$sourceId:$folder"

    fun titleOf(source: Source, folder: String) =
        folder.trimEnd('/').substringAfterLast('/').ifEmpty { source.name }

    fun items(p: BookProgress): List<MediaItem> {
        val sourceName = App.sources.get(p.sourceId)?.name.orEmpty()
        return p.files.mapIndexed { i, path ->
            val uri = SourceUris.of(p.sourceId, path)
            val name = path.substringAfterLast('/').substringBeforeLast('.')
            MediaItem.Builder()
                .setMediaId(uri.toString())
                .setUri(uri)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(name)
                        .setAlbumTitle(p.title)
                        .setArtist(p.title)
                        .setSubtitle(sourceName)
                        .setTrackNumber(i + 1)
                        .setTotalTrackCount(p.files.size)
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .apply {
                            val art = ArtworkStore.cachedUriFor(App.instance, p.key, p.coverPath)
                                ?: p.coverPath?.takeIf { it != ArtworkStore.EMBEDDED }
                                    ?.let { SourceUris.of(p.sourceId, it) }
                            if (art != null) setArtworkUri(art)
                        }
                        .setExtras(Bundle().apply { putString(EXTRA_BOOK_KEY, p.key) })
                        .build(),
                )
                .build()
        }
    }

    /**
     * Zapisuje książkę i zaczyna odtwarzanie. [startIndex] = konkretny plik wybrany przez użytkownika;
     * null = wznów od zapamiętanego miejsca.
     */
    fun play(
        player: Player,
        source: Source,
        folder: String,
        files: List<String>,
        startIndex: Int?,
        coverPath: String? = null,
    ) {
        val key = key(source.id, folder)
        App.progress.saveBook(key, source.id, folder, titleOf(source, folder), files, coverPath)
        val p = App.progress.get(key) ?: return
        play(player, p, startIndex)
    }

    fun play(player: Player, p: BookProgress, startIndex: Int? = null) {
        val items = items(p)
        if (items.isEmpty()) return
        val (idx, pos) = when {
            startIndex != null && startIndex == p.index -> startIndex to p.positionMs
            startIndex != null -> startIndex to 0L
            p.index in items.indices -> p.index to p.positionMs
            else -> 0 to 0L
        }
        player.setMediaItems(items, idx, pos)
        player.prepare()
        player.play()
    }
}

/** Pobieranie całej książki do cache (do słuchania offline). */
object BookDownloader {
    data class State(
        val bookKey: String,
        val done: Int,
        val total: Int,
        val currentBytes: Long = 0,
        val running: Boolean = true,
        val error: String? = null,
    )

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    private var job: Job? = null
    @Volatile private var writer: CacheWriter? = null

    fun start(ctx: Context, bookKey: String, uris: List<android.net.Uri>, coverPath: String? = null) {
        cancel()
        val app = ctx.applicationContext
        job = App.scope.launch(Dispatchers.IO) {
            val ds = PlayerCache.cacheDataSourceFactory(app).createDataSource()
            try {
                val progress = App.progress.get(bookKey)
                val source = progress?.let { App.sources.get(it.sourceId) }
                if (coverPath != null && progress != null && source != null) {
                    runCatching { ArtworkStore.cacheCover(app, source, bookKey, coverPath) }
                }
                uris.forEachIndexed { i, u ->
                    ensureActive()
                    _state.value = State(bookKey, i, uris.size)
                    val w = CacheWriter(ds, DataSpec(u), null) { _, cached, _ ->
                        _state.value = _state.value?.copy(currentBytes = cached)
                    }
                    writer = w
                    w.cache()
                }
                _state.value = State(bookKey, uris.size, uris.size, running = false)
            } catch (e: CancellationException) {
                _state.value = null
                throw e
            } catch (e: Exception) {
                _state.value = _state.value?.copy(running = false, error = e.message ?: e.javaClass.simpleName)
            } finally {
                writer = null
            }
        }
    }

    fun cancel() {
        writer?.cancel()
        job?.cancel()
        job = null
        _state.value = null
    }
}
