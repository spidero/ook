package pl.biesforge.ook.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.biesforge.ook.App
import pl.biesforge.ook.R
import pl.biesforge.ook.data.SourceType
import pl.biesforge.ook.playback.BookDownloader
import pl.biesforge.ook.playback.Books
import pl.biesforge.ook.playback.PlayerCache
import pl.biesforge.ook.playback.SourceUris
import pl.biesforge.ook.remote.Remote
import pl.biesforge.ook.remote.RemoteEntry
import pl.biesforge.ook.remote.AudioFiles
import pl.biesforge.ook.remote.CoverFiles

private data class BrowseListing(val sourceId: String, val path: String, val reload: Int, val entries: List<RemoteEntry>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    sourceId: String,
    path: String,
    controller: MediaController?,
    onOpenDir: (String) -> Unit,
    onBack: () -> Unit,
    onPlaying: () -> Unit,
) {
    val ctx = LocalContext.current
    val source = remember(sourceId) { App.sources.get(sourceId) }
    var listing by remember { mutableStateOf<BrowseListing?>(null) }
    var cached by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val download by BookDownloader.state.collectAsState()
    val recent by App.progress.recent.collectAsState()

    if (source == null) {
        Text(stringResource(R.string.source_deleted), Modifier.padding(16.dp))
        return
    }
    val bookKey = Books.key(source.id, path)
    val progress = recent.firstOrNull { it.key == bookKey }
    val downloadDone = download?.takeIf { it.bookKey == bookKey }?.done
    val entries = listing?.takeIf { it.sourceId == sourceId && it.path == path && it.reload == reload }?.entries

    LaunchedEffect(sourceId, path, reload) {
        listing = null
        cached = emptySet()
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { Remote.browser(source).list(source, path) }
        }
        result.onSuccess { list -> listing = BrowseListing(sourceId, path, reload, list) }
            .onFailure { e ->
                if (source.type == SourceType.LOCAL) {
                    error = e.message ?: e.javaClass.simpleName
                    return@LaunchedEffect
                }
                // Offline: jeśli książka była już słuchana, pokaż pliki z zapamiętanej listy (z cache).
                val p = App.progress.get(bookKey)
                if (p != null) {
                    listing = BrowseListing(sourceId, path, reload, p.files.map { RemoteEntry(it.substringAfterLast('/'), it, false) })
                    error = ctx.getString(R.string.offline_cached_list, e.message ?: e.javaClass.simpleName)
                } else {
                    error = e.message ?: e.javaClass.simpleName
                }
            }
    }

    LaunchedEffect(sourceId, path, reload, listing, downloadDone) {
        val current = listing?.takeIf { it.sourceId == sourceId && it.path == path && it.reload == reload }?.entries
            ?: return@LaunchedEffect
        val audio = current.filter { !it.isDir && AudioFiles.isAudio(it.name) }
        cached = if (source.type == SourceType.LOCAL) {
            audio.map { it.path }.toSet()
        } else {
            withContext(Dispatchers.IO) {
                audio.filter { PlayerCache.isFullyCached(ctx, SourceUris.of(source.id, it.path)) }
                    .map { it.path }.toSet()
            }
        }
    }

    val coverPath = CoverFiles.choose(entries.orEmpty())?.path
    val files = entries.orEmpty().filter { !it.isDir && AudioFiles.isAudio(it.name) }
    val filePaths = files.map { it.path }
    val visibleEntries = entries.orEmpty().filter { it.isDir || AudioFiles.isAudio(it.name) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(Books.titleOf(source, path), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${source.name} · $path",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) } },
                actions = { IconButton(onClick = { reload++ }) { Icon(Icons.Default.Refresh, stringResource(R.string.action_refresh)) } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }

            if (entries == null && error == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    // The header scrolls with the files, so the list stays reachable in landscape.
                    if (files.isNotEmpty()) {
                        item(key = "header") {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BookArtwork(
                                    progress = progress,
                                    source = source,
                                    folder = path,
                                    coverPath = coverPath,
                                    modifier = Modifier.fillMaxWidth().height(160.dp),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(
                                        enabled = controller != null,
                                        onClick = {
                                            controller?.let { Books.play(it, source, path, filePaths, null, coverPath); onPlaying() }
                                        },
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null)
                                        Text(
                                            if (progress != null && (progress.index > 0 || progress.positionMs > 0))
                                                stringResource(R.string.continue_chapter, progress.index + 1, files.size, formatTime(progress.positionMs))
                                            else stringResource(R.string.play_from_start),
                                        )
                                    }
                                }
                                if (source.type == SourceType.LOCAL) {
                                    Text(stringResource(R.string.local_folder_available), color = MaterialTheme.colorScheme.secondary)
                                } else {
                                    val dl = download?.takeIf { it.bookKey == bookKey }
                                    when {
                                        dl != null && dl.running -> {
                                            Text(stringResource(R.string.downloading_progress, dl.done + 1, dl.total, formatBytes(dl.currentBytes)))
                                            LinearProgressIndicator(
                                                progress = { dl.done.toFloat() / dl.total },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            TextButton(onClick = { BookDownloader.cancel() }) { Text(stringResource(R.string.download_cancel)) }
                                        }
                                        cached.size == files.size -> Text(
                                            stringResource(R.string.full_book_cached),
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = {
                                                App.progress.saveBook(bookKey, source.id, path, Books.titleOf(source, path), filePaths, coverPath)
                                                BookDownloader.start(ctx, bookKey, filePaths.map { SourceUris.of(source.id, it) }, coverPath)
                                            }) {
                                                Icon(Icons.Default.Download, null)
                                                Text(" " + stringResource(R.string.download_to_cache, cached.size, files.size))
                                            }
                                        }
                                    }
                                    dl?.error?.let { Text(stringResource(R.string.download_error, it), color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                    itemsIndexed(visibleEntries, key = { _, e -> e.path }) { _, e ->
                        if (e.isDir) {
                            ListItem(
                                headlineContent = { Text(e.name) },
                                leadingContent = {
                                    BookArtwork(source = source, folder = e.path, modifier = Modifier.size(48.dp))
                                },
                                modifier = Modifier.clickable { onOpenDir(e.path) },
                            )
                        } else {
                            val fileIdx = filePaths.indexOf(e.path)
                            val isCurrent = progress != null && progress.index == fileIdx
                            ListItem(
                                headlineContent = {
                                    Text(
                                        e.name,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                supportingContent = if (e.size > 0) ({ Text(formatBytes(e.size)) }) else null,
                                leadingContent = { Icon(Icons.Default.AudioFile, null) },
                                trailingContent = if (source.type != SourceType.LOCAL && e.path in cached) ({ Icon(Icons.Default.CloudDone, stringResource(R.string.in_cache)) }) else null,
                                modifier = Modifier.clickable(enabled = controller != null) {
                                    controller?.let { Books.play(it, source, path, filePaths, fileIdx, coverPath); onPlaying() }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
