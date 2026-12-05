package pl.biesforge.sluchacz.playback

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Settings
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

    fun dataSourceFactory(ctx: Context): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(get(ctx))
        .setUpstreamDataSourceFactory(SourceDataSource.Factory(App.sources))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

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
