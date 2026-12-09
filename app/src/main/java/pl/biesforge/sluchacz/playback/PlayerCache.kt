package pl.biesforge.sluchacz.playback

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Settings
import pl.biesforge.sluchacz.data.SourceRepository
import pl.biesforge.sluchacz.data.SourceType
import java.io.File

/**
 * Wspólny cache na dysku. Wszystko co zostało odsłuchane lub pobrane ląduje tutaj
 * i przy kolejnym odtworzeniu jest czytane lokalnie (działa też bez internetu).
 * Gdy cache się zapełni, usuwane są najdawniej używane fragmenty (LRU).
 */
object PlayerCache {
    @Volatile
    private var cache: SimpleCache? = null

    fun get(ctx: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: create(ctx.applicationContext).also { cache = it }
    }

    private fun create(ctx: Context): SimpleCache {
        val maxBytes = Settings.cacheSizeMb(ctx) * 1024L * 1024L
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "audio-cache")
        return SimpleCache(dir, LeastRecentlyUsedCacheEvictor(maxBytes), StandaloneDatabaseProvider(ctx))
    }

    fun cacheDataSourceFactory(ctx: Context): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(get(ctx))
        .setUpstreamDataSourceFactory(SourceDataSource.Factory(App.sources))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun dataSourceFactory(ctx: Context): DataSource.Factory {
        val cacheFactory = cacheDataSourceFactory(ctx)
        return RoutingDataSource.Factory(App.sources, cacheFactory, SourceDataSource.Factory(App.sources))
    }

    fun usedBytes(ctx: Context): Long = get(ctx).cacheSpace

    fun isFullyCached(ctx: Context, uri: Uri): Boolean {
        val c = get(ctx)
        val key = uri.toString()
        val len = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return len > 0 && c.isCached(key, 0, len)
    }

    fun remove(ctx: Context, uris: List<Uri>) {
        val c = get(ctx)
        uris.forEach { runCatching { c.removeResource(it.toString()) } }
    }

    fun clear(ctx: Context) {
        val c = get(ctx)
        c.keys.toList().forEach { runCatching { c.removeResource(it) } }
    }
}

/** Sends local SAF content directly to ContentDataSource, bypassing the audio cache. */
private class RoutingDataSource(
    private val sources: SourceRepository,
    private val cached: DataSource,
    private val direct: DataSource,
) : DataSource {
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        cached.addTransferListener(transferListener)
        direct.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val source = if (uri.scheme == SourceUris.SCHEME) sources.get(uri.authority.orEmpty()) else null
        val selected = if (source?.type == SourceType.LOCAL) direct else cached
        delegate = selected
        return selected.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate?.read(buffer, offset, length) ?: throw java.io.IOException("Source not opened")

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            delegate?.close()
        } finally {
            delegate = null
        }
    }

    class Factory(
        private val sources: SourceRepository,
        private val cached: DataSource.Factory,
        private val direct: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RoutingDataSource(sources, cached.createDataSource(), direct.createDataSource())
    }
}
