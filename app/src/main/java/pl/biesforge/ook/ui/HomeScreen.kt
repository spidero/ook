package pl.biesforge.ook.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.biesforge.ook.App
import pl.biesforge.ook.R
import pl.biesforge.ook.data.Settings
import pl.biesforge.ook.data.Source
import pl.biesforge.ook.playback.Books
import pl.biesforge.ook.playback.PlayerCache

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    controller: MediaController?,
    onAddSource: () -> Unit,
    onEditSource: (String) -> Unit,
    onOpenSource: (Source) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val sources by App.sources.sources.collectAsState()
    val recent by App.progress.recent.collectAsState()
    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddSource) {
                Icon(Icons.Default.Add, stringResource(R.string.add_source))
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (recent.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.recently_played)) }
                items(recent.take(6), key = { "r" + it.key }) { b ->
                    ListItem(
                        headlineContent = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(stringResource(R.string.chapter_progress, b.index + 1, b.files.size, formatTime(b.positionMs)))
                        },
                        leadingContent = { BookArtwork(progress = b, modifier = Modifier.width(48.dp).height(48.dp)) },
                        trailingContent = {
                            IconButton(onClick = { App.progress.delete(b.key) }) {
                                Icon(Icons.Default.Close, stringResource(R.string.remove_from_list))
                            }
                        },
                        modifier = Modifier.clickable(enabled = controller != null) {
                            controller?.let { Books.play(it, b); onOpenPlayer() }
                        },
                    )
                }
                item { HorizontalDivider() }
            }

            item { SectionHeader(stringResource(R.string.sources_header)) }
            if (sources.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.sources_empty_hint),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(sources, key = { it.id }) { s ->
                ListItem(
                    headlineContent = { Text(s.name) },
                    supportingContent = { Text("${s.type.label} · ${s.url}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Icon(Icons.Default.Cloud, null) },
                    trailingContent = {
                        IconButton(onClick = { onEditSource(s.id) }) {
                            Icon(Icons.Default.Edit, stringResource(R.string.action_edit))
                        }
                    },
                    modifier = Modifier.clickable { onOpenSource(s) },
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (showSettings) SettingsDialog(onDismiss = { showSettings = false })
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingsDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizeText by remember { mutableStateOf(Settings.cacheSizeMb(ctx).toString()) }
    var used by remember { mutableLongStateOf(0L) }
    var clearing by remember { mutableStateOf(false) }

    LaunchedEffect(ctx) {
        used = withContext(Dispatchers.IO) { PlayerCache.usedBytes(ctx) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = sizeText,
                    onValueChange = { sizeText = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.cache_max_size_label)) },
                    supportingText = { Text(stringResource(R.string.cache_size_restart_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Text(stringResource(R.string.cache_used, formatBytes(used)))
                OutlinedButton(
                    enabled = !clearing,
                    onClick = {
                        scope.launch {
                            clearing = true
                            try {
                                used = withContext(Dispatchers.IO) {
                                    PlayerCache.clear(ctx)
                                    PlayerCache.usedBytes(ctx)
                                }
                            } finally {
                                clearing = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.cache_clear))
                }
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text(stringResource(R.string.battery_optimization)) }
                Text(
                    stringResource(R.string.battery_optimization_hint, stringResource(R.string.app_name)),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://biesgames.eu/privacy/ook")))
                }) { Text(stringResource(R.string.privacy_policy)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                sizeText.toLongOrNull()?.let { Settings.setCacheSizeMb(ctx, it) }
                onDismiss()
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun MiniPlayer(controller: MediaController?, s: PlayerSnapshot, onClick: () -> Unit) {
    val recent by App.progress.recent.collectAsState()
    val progress = recent.firstOrNull { it.key == s.bookKey }
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column {
            LinearProgressIndicator(
                progress = { if (s.duration > 0) s.position.toFloat() / s.duration else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BookArtwork(progress = progress, modifier = Modifier.width(48.dp).height(48.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.book, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        s.error ?: s.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (s.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { controller?.togglePlay() }) {
                    Icon(if (s.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(R.string.action_play_pause))
                }
            }
        }
    }
}
