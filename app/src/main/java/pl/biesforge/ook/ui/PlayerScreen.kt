package pl.biesforge.ook.ui

import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.delay
import pl.biesforge.ook.R
import pl.biesforge.ook.App
import pl.biesforge.ook.playback.SleepTimer

private val SPEEDS = listOf(0.75f, 0.9f, 1.0f, 1.1f, 1.25f, 1.4f, 1.5f, 1.75f, 2.0f)
private val SLEEP_OPTIONS = listOf(10, 15, 20, 30, 45, 60, 90)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(controller: MediaController?, s: PlayerSnapshot, onBack: () -> Unit) {
    val recent by App.progress.recent.collectAsState()
    val currentBook = recent.firstOrNull { it.key == s.bookKey }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.book.ifEmpty { stringResource(R.string.player_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { pad ->
        if (controller == null || !s.hasMedia) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.nothing_playing))
            }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
            if (maxWidth > maxHeight && maxHeight < 480.dp) {
                // Phone in landscape: too low to stack the cover, controls and chapters.
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f)) {
                        BookArtwork(
                            progress = currentBook,
                            modifier = Modifier.fillMaxWidth().height(120.dp).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        )
                        ChapterList(controller, s)
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        PlayerControls(controller, s)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BookArtwork(progress = currentBook, modifier = Modifier.fillMaxWidth().height(220.dp).padding(bottom = 16.dp))
                        PlayerControls(controller, s)
                    }
                    HorizontalDivider()
                    ChapterList(controller, s)
                }
            }
        }
    }
}

/** Title, seek bar and buttons; the caller provides the centered column. */
@Composable
private fun PlayerControls(controller: MediaController, s: PlayerSnapshot) {
    Text(
        s.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Text(stringResource(R.string.chapter_of, s.index + 1, s.count), style = MaterialTheme.typography.bodyMedium)
    s.error?.let {
        Text(stringResource(R.string.error_with_message, it), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    }

    SeekBar(controller, s)

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { controller.seekToPreviousMediaItem() }, enabled = s.index > 0) {
            Icon(Icons.Default.SkipPrevious, stringResource(R.string.chapter_previous))
        }
        IconButton(onClick = { controller.seekBack() }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Default.Replay30, stringResource(R.string.seek_back_30), Modifier.size(36.dp))
        }
        FilledIconButton(
            onClick = { controller.togglePlay() },
            modifier = Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(),
        ) {
            if (s.buffering && !s.isPlaying) CircularProgressIndicator(Modifier.size(32.dp))
            else Icon(
                if (s.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                stringResource(R.string.action_play_pause), Modifier.size(40.dp),
            )
        }
        IconButton(onClick = { controller.seekForward() }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Default.Forward30, stringResource(R.string.seek_forward_30), Modifier.size(36.dp))
        }
        IconButton(onClick = { controller.seekToNextMediaItem() }, enabled = s.index < s.count - 1) {
            Icon(Icons.Default.SkipNext, stringResource(R.string.chapter_next))
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SpeedChip(controller, s.speed)
        SleepChip(controller)
    }
}

@Composable
private fun SeekBar(controller: MediaController, s: PlayerSnapshot) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    val dur = s.duration.coerceAtLeast(1)
    val value = if (dragging) dragValue else s.position.toFloat() / dur
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = { dragging = true; dragValue = it },
        onValueChangeFinished = {
            controller.seekTo((dragValue * dur).toLong())
            dragging = false
        },
        enabled = s.duration > 0,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(if (dragging) (dragValue * dur).toLong() else s.position), style = MaterialTheme.typography.bodySmall)
        val left = ((s.duration - s.position) / s.speed.coerceAtLeast(0.1f)).toLong()
        Text("-${formatTime(left.coerceAtLeast(0))}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SpeedChip(controller: MediaController, speed: Float) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text("${speed}x") },
            leadingIcon = { Icon(Icons.Default.Speed, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SPEEDS.forEach { sp ->
                DropdownMenuItem(
                    text = { Text("${sp}x") },
                    onClick = { controller.playbackParameters = PlaybackParameters(sp); open = false },
                )
            }
        }
    }
}

@Composable
private fun SleepChip(controller: MediaController) {
    var open by remember { mutableStateOf(false) }
    val endsAt by SleepTimer.endsAt.collectAsState()
    val endOfChapter by SleepTimer.endOfChapter.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    fun send(minutes: Int) {
        controller.sendCustomCommand(
            SessionCommand(SleepTimer.CMD, Bundle.EMPTY),
            Bundle().apply { putInt(SleepTimer.ARG_MINUTES, minutes) },
        )
        open = false
    }

    val label = when {
        endsAt != null -> stringResource(R.string.sleep_in, formatTime((endsAt!! - now).coerceAtLeast(0)))
        endOfChapter -> stringResource(R.string.sleep_end_of_chapter)
        else -> stringResource(R.string.sleep_timer)
    }
    Box {
        AssistChip(onClick = { open = true }, label = { Text(label) }, leadingIcon = { Icon(Icons.Default.Bedtime, null) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (endsAt != null || endOfChapter) {
                DropdownMenuItem(text = { Text(stringResource(R.string.sleep_turn_off)) }, onClick = { send(0) })
            }
            SLEEP_OPTIONS.forEach { m ->
                DropdownMenuItem(text = { Text(stringResource(R.string.sleep_minutes, m)) }, onClick = { send(m) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.sleep_at_end_of_chapter)) }, onClick = { send(SleepTimer.END_OF_CHAPTER) })
        }
    }
}

@Composable
private fun ChapterList(controller: MediaController, s: PlayerSnapshot) {
    val listState = rememberLazyListState()
    LaunchedEffect(s.index) {
        if (s.index > 2) listState.scrollToItem(s.index - 2)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(s.count) { i ->
            val title = if (i < controller.mediaItemCount) {
                controller.getMediaItemAt(i).mediaMetadata.title?.toString()
            } else null
            val current = i == s.index
            ListItem(
                headlineContent = {
                    Text(
                        "${i + 1}. ${title ?: stringResource(R.string.chapter_number, i + 1)}",
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier.clickable { controller.seekTo(i, 0) },
            )
        }
    }
}
