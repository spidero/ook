package pl.biesforge.sluchacz.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.delay

data class PlayerSnapshot(
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val title: String = "",
    val book: String = "",
    val bookKey: String? = null,
    val index: Int = 0,
    val count: Int = 0,
    val position: Long = 0,
    val duration: Long = 0,
    val speed: Float = 1f,
    val error: String? = null,
)

fun snapshotOf(p: Player): PlayerSnapshot {
    val md = p.mediaMetadata
    return PlayerSnapshot(
        hasMedia = p.mediaItemCount > 0,
        isPlaying = p.isPlaying,
        buffering = p.playbackState == Player.STATE_BUFFERING,
        title = md.title?.toString().orEmpty(),
        book = md.albumTitle?.toString().orEmpty(),
        bookKey = p.currentMediaItem?.mediaMetadata?.extras
            ?.getString(pl.biesforge.sluchacz.playback.Books.EXTRA_BOOK_KEY),
        index = p.currentMediaItemIndex,
        count = p.mediaItemCount,
        position = p.currentPosition.coerceAtLeast(0),
        duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0,
        speed = p.playbackParameters.speed,
        error = p.playerError?.let { e -> e.cause?.message ?: e.message },
    )
}

@Composable
fun rememberPlayerSnapshot(player: Player?): State<PlayerSnapshot> {
    val state: MutableState<PlayerSnapshot> = remember { mutableStateOf(PlayerSnapshot()) }
    LaunchedEffect(player) {
        if (player == null) {
            state.value = PlayerSnapshot()
            return@LaunchedEffect
        }
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                state.value = snapshotOf(p)
            }
        }
        player.addListener(listener)
        try {
            while (true) {
                state.value = snapshotOf(player)
                delay(500)
            }
        } finally {
            player.removeListener(listener)
        }
    }
    return state
}

/** Wznów po błędzie (np. zerwane Wi-Fi) albo zwykłe play/pause. */
fun Player.togglePlay() {
    if (isPlaying) {
        pause()
    } else {
        if (playbackState == Player.STATE_IDLE) prepare()
        if (playbackState == Player.STATE_ENDED) seekTo(0, 0)
        play()
    }
}

fun formatTime(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
    else -> "${b / 1024} kB"
}
