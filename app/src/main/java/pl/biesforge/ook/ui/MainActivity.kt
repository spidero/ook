package pl.biesforge.ook.ui

import android.Manifest
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import pl.biesforge.ook.playback.PlaybackService

sealed interface Screen {
    data object Home : Screen
    data class EditSource(val id: String?) : Screen
    data class Browse(val sourceId: String, val path: String) : Screen
    data object Player : Screen
}

private val ScreenStackSaver: Saver<SnapshotStateList<Screen>, Any> = listSaver(
    save = { stack -> stack.map(::encodeScreen) },
    restore = { saved ->
        saved.mapNotNull(::decodeScreen)
            .ifEmpty { listOf(Screen.Home) }
            .let { screens ->
                if (screens.first() == Screen.Home) screens else listOf(Screen.Home) + screens
            }
            .toMutableStateList()
    },
)

private fun encodeScreen(screen: Screen): String = when (screen) {
    Screen.Home -> "home"
    Screen.Player -> "player"
    is Screen.EditSource -> screen.id?.let { "edit|id|${Uri.encode(it)}" } ?: "edit|new"
    is Screen.Browse -> "browse|${Uri.encode(screen.sourceId)}|${Uri.encode(screen.path)}"
}

private fun decodeScreen(value: String): Screen? {
    val parts = value.split('|')
    return when {
        value == "home" -> Screen.Home
        value == "player" -> Screen.Player
        parts.size == 2 && parts[0] == "edit" && parts[1] == "new" -> Screen.EditSource(null)
        parts.size == 3 && parts[0] == "edit" && parts[1] == "id" ->
            Screen.EditSource(Uri.decode(parts[2]))
        parts.size == 3 && parts[0] == "browse" ->
            Screen.Browse(Uri.decode(parts[1]), Uri.decode(parts[2]))
        else -> null
    }
}

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so keep light system bar icons regardless of the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFE0C483),
                    secondary = Color(0xFF9DBF9E),
                    background = Color(0xFF1B1B1F),
                    surface = Color(0xFF1B1B1F),
                ),
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(controller)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        lifecycleScope.launch {
            controller = runCatching { MediaController.Builder(this@MainActivity, token).buildAsync().await() }
                .getOrNull()
        }
    }

    override fun onStop() {
        controller?.release()
        controller = null
        super.onStop()
    }
}

@Composable
private fun AppRoot(controller: MediaController?) {
    val stack = rememberSaveable(saver = ScreenStackSaver) { mutableStateListOf(Screen.Home) }
    val current = stack.last()
    fun push(s: Screen) = stack.add(s)
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = stack.size > 1) { pop() }
    val snapshot by rememberPlayerSnapshot(controller)

    // safeDrawing covers system bars, display cutouts and the on-screen keyboard.
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Box(Modifier.weight(1f)) {
            when (current) {
                Screen.Home -> HomeScreen(
                    controller = controller,
                    onAddSource = { push(Screen.EditSource(null)) },
                    onEditSource = { push(Screen.EditSource(it)) },
                    onOpenSource = { s -> push(Screen.Browse(s.id, s.rootPath)) },
                    onOpenPlayer = { push(Screen.Player) },
                )
                is Screen.EditSource -> EditSourceScreen(current.id, onDone = ::pop)
                is Screen.Browse -> BrowseScreen(
                    sourceId = current.sourceId,
                    path = current.path,
                    controller = controller,
                    onOpenDir = { push(Screen.Browse(current.sourceId, it)) },
                    onBack = ::pop,
                    onPlaying = { push(Screen.Player) },
                )
                Screen.Player -> PlayerScreen(controller, snapshot, onBack = ::pop)
            }
        }
        if (current != Screen.Player && snapshot.hasMedia) {
            MiniPlayer(controller, snapshot, onClick = { push(Screen.Player) })
        }
    }
}
