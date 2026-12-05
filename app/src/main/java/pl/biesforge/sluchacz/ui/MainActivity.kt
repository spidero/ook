package pl.biesforge.sluchacz.ui

import android.Manifest
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import pl.biesforge.sluchacz.playback.PlaybackService

sealed interface Screen {
    data object Home : Screen
    data class EditSource(val id: String?) : Screen
    data class Browse(val sourceId: String, val path: String) : Screen
    data object Player : Screen
}

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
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
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val current = stack.last()
    fun push(s: Screen) = stack.add(s)
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = stack.size > 1) { pop() }
    val snapshot by rememberPlayerSnapshot(controller)

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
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
