package pl.biesforge.sluchacz.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.R
import pl.biesforge.sluchacz.data.BookProgress
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.playback.ArtworkStore
import pl.biesforge.sluchacz.playback.Books
import pl.biesforge.sluchacz.playback.SourceUris
import java.io.File

@Composable
fun BookArtwork(
    modifier: Modifier = Modifier,
    progress: BookProgress? = null,
    source: Source? = null,
    folder: String? = null,
    coverPath: String? = null,
) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    val sourceId = progress?.sourceId ?: source?.id
    val bookFolder = progress?.folder ?: folder
    val bookKey = progress?.key ?: if (sourceId != null && bookFolder != null) Books.key(sourceId, bookFolder) else null
    val savedCoverPath = progress?.coverPath ?: coverPath

    LaunchedEffect(bookKey, sourceId, bookFolder, savedCoverPath) {
        bitmap = null
        val uri = withContext(Dispatchers.IO) {
            if (bookKey == null || sourceId == null || bookFolder == null) return@withContext null
            val bookSource = source ?: App.sources.get(sourceId) ?: return@withContext null
            val resolved = ArtworkStore.resolve(context, bookSource, bookKey, bookFolder, savedCoverPath)
            if (progress != null && resolved != null && resolved != progress.coverPath) {
                App.progress.saveCoverPath(bookKey, resolved)
            }
            if (resolved == null) null
            else ArtworkStore.cachedUriFor(context, bookKey, resolved)
                ?: resolved.takeIf { it != ArtworkStore.EMBEDDED }?.let { SourceUris.of(sourceId, it) }
        }
        bitmap = withContext(Dispatchers.IO) { decodeArtwork(context = context, uri = uri) }
    }

    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val art = bitmap
        if (art != null) {
            Image(
                bitmap = art.asImageBitmap(),
                contentDescription = stringResource(R.string.book_cover),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Default.MenuBook, stringResource(R.string.book_cover), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun decodeArtwork(context: android.content.Context, uri: Uri?): Bitmap? = runCatching {
    when (uri?.scheme) {
        "file" -> BitmapFactory.decodeFile(uri.path)
        "content" -> context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        "src" -> null
        else -> uri?.path?.let { File(it) }?.takeIf(File::isFile)?.let { BitmapFactory.decodeFile(it.path) }
    }
}.getOrNull()
