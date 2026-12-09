package pl.biesforge.sluchacz.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.datasource.DataSpec
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.remote.CoverFiles
import pl.biesforge.sluchacz.remote.Remote
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Small, scaled cover images kept separately from the LRU audio stream cache. */
object ArtworkStore {
    const val EMBEDDED = "@embedded"
    private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
    private const val MAX_DIMENSION = 640
    private val bookLocks = ConcurrentHashMap<String, Any>()

    fun cachedBookUri(context: Context, key: String): Uri? =
        fileForBook(context, key).takeIf { it.isFile }?.let(Uri::fromFile)

    /** Finds the preferred image in a book folder, downloads it through the source's authenticated data path and caches a scaled copy. */
    fun resolve(context: Context, source: Source, bookKey: String, folder: String, preferredPath: String? = null): String? {
        val lock = bookLocks.getOrPut(bookKey) { Any() }
        return synchronized(lock) { resolveLocked(context, source, bookKey, folder, preferredPath) }
    }

    private fun resolveLocked(context: Context, source: Source, bookKey: String, folder: String, preferredPath: String?): String? {
        if (preferredPath == EMBEDDED) return EMBEDDED.takeIf { fileForBook(context, bookKey).isFile }
        val selected = preferredPath?.let { path ->
            pl.biesforge.sluchacz.remote.RemoteEntry(path.substringAfterLast('/'), path, false)
        } ?: runCatching {
            CoverFiles.choose(Remote.browser(source).list(source, folder))
        }.getOrNull()

        if (selected == null) {
            return markerFile(context, bookKey).takeIf { fileForBook(context, bookKey).isFile && it.isFile }
                ?.readText()
        }
        val file = fileForBook(context, bookKey)
        val marker = markerFile(context, bookKey)
        if (file.isFile && marker.takeIf { it.isFile }?.readText() == selected.path) return selected.path
        val bytes = readSource(SourceUris.of(source.id, selected.path)) ?: return null
        if (saveScaled(context, bookKey, bytes)) {
            marker.writeText(selected.path)
            return selected.path
        }
        return null
    }

    fun storeEmbedded(context: Context, bookKey: String, bytes: ByteArray) {
        val lock = bookLocks.getOrPut(bookKey) { Any() }
        synchronized(lock) {
            if (saveScaled(context, bookKey, bytes)) {
                val marker = markerFile(context, bookKey)
                if (!marker.exists()) marker.writeText(EMBEDDED)
                if (App.progress.get(bookKey)?.coverPath.isNullOrBlank()) {
                    App.progress.saveCoverPath(bookKey, EMBEDDED)
                }
            }
        }
    }

    fun cachedUriFor(context: Context, bookKey: String, coverPath: String?): Uri? {
        val image = fileForBook(context, bookKey)
        if (!image.isFile) return null
        val storedSource = markerFile(context, bookKey).takeIf { it.isFile }?.readText()
        return if (coverPath == EMBEDDED || coverPath == null || storedSource == coverPath) Uri.fromFile(image) else null
    }

    fun cacheCover(context: Context, source: Source, bookKey: String, path: String) {
        if (path == EMBEDDED) return
        resolve(context, source, bookKey, "", path)
    }

    private fun readSource(uri: Uri): ByteArray? {
        val source = SourceUris.of(uri.authority.orEmpty(), uri.path ?: "/")
        val dataSource = SourceDataSource.Factory(App.sources).createDataSource()
        return try {
            dataSource.open(DataSpec(source))
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (output.size() <= MAX_SOURCE_BYTES) {
                val count = dataSource.read(buffer, 0, minOf(buffer.size, MAX_SOURCE_BYTES + 1 - output.size()))
                if (count < 0) break
                output.write(buffer, 0, count)
            }
            output.toByteArray().takeIf { it.size <= MAX_SOURCE_BYTES }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { dataSource.close() }
        }
    }

    private fun saveScaled(context: Context, bookKey: String, bytes: ByteArray): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION * 2) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching false
        try {
            val scale = minOf(1f, MAX_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height))
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            ) else bitmap
            try {
                val file = fileForBook(context, bookKey)
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, "${file.name}.tmp")
                temp.outputStream().use { output -> scaled.compress(Bitmap.CompressFormat.JPEG, 88, output) }
                if (file.exists() && !file.delete()) throw IllegalStateException("Cannot replace cached cover")
                if (!temp.renameTo(file)) throw IllegalStateException("Cannot save cached cover")
                true
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }.getOrDefault(false)

    private fun fileForBook(context: Context, key: String) = File(directory(context), "${digest(key)}.jpg")
    private fun markerFile(context: Context, key: String) = File(directory(context), "${digest(key)}.path")
    private fun directory(context: Context) = File(context.cacheDir, "book-covers")
    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
