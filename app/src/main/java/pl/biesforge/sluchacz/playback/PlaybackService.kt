package pl.biesforge.sluchacz.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Settings
import pl.biesforge.sluchacz.ui.MainActivity

/** Stan wyłącznika czasowego – czytany przez UI (ten sam proces). */
object SleepTimer {
    const val CMD = "pl.biesforge.sluchacz.SLEEP"
    const val ARG_MINUTES = "minutes"
    /** Wartość specjalna: zatrzymaj na końcu bieżącego rozdziału. */
    const val END_OF_CHAPTER = -1

    /** Czas (System.currentTimeMillis) zatrzymania albo null. */
    val endsAt = MutableStateFlow<Long?>(null)
    val endOfChapter = MutableStateFlow(false)
    val active: StateFlow<Long?> get() = endsAt
}

/**
 * Serwis odtwarzania. Działa jako foreground service z powiadomieniem multimedialnym,
 * więc słuchanie trwa przy wyłączonym ekranie. WAKE_MODE_NETWORK trzyma CPU i Wi-Fi.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = MainScope()
    private var sleepJob: Job? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(PlayerCache.dataSourceFactory(this)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pauza po wyjęciu słuchawek
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(30_000)
            .setSeekForwardIncrementMs(30_000)
            .build()
        player.playbackParameters = PlaybackParameters(Settings.speed(this))

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = saveProgress()

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                saveProgress()
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && SleepTimer.endOfChapter.value) {
                    player.pause()
                    SleepTimer.endOfChapter.value = false
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) = saveProgress()

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
                Settings.setSpeed(this@PlaybackService, playbackParameters.speed)

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                val key = mediaMetadata.extras?.getString(Books.EXTRA_BOOK_KEY)
                    ?: player.currentMediaItem?.mediaMetadata?.extras?.getString(Books.EXTRA_BOOK_KEY)
                    ?: return
                val artwork = mediaMetadata.artworkData ?: return
                val progress = App.progress.get(key) ?: return
                if (!progress.coverPath.isNullOrBlank() && progress.coverPath != ArtworkStore.EMBEDDED) return
                val copy = artwork.copyOf()
                App.scope.launch(Dispatchers.IO) { ArtworkStore.storeEmbedded(this@PlaybackService, key, copy) }
            }
        })

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(Callback())
            .setBitmapLoader(
                CacheBitmapLoader(
                    DataSourceBitmapLoader(
                        DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get(),
                        DefaultDataSource.Factory(this, SourceDataSource.Factory(App.sources)),
                        null,
                        640,
                    ),
                ),
            )
            .build()

        // Zapis pozycji co 5 s podczas słuchania.
        scope.launch {
            while (isActive) {
                delay(5_000)
                if (player.isPlaying) saveProgress()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveProgress()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        saveProgress()
        sleepJob?.cancel()
        sleepJob = null
        SleepTimer.endsAt.value = null
        SleepTimer.endOfChapter.value = false
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun saveProgress() {
        val item = player.currentMediaItem ?: return
        val key = item.mediaMetadata.extras?.getString(Books.EXTRA_BOOK_KEY) ?: return
        App.progress.savePosition(key, player.currentMediaItemIndex, player.currentPosition.coerceAtLeast(0))
    }

    private fun setSleep(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        player.volume = 1f
        SleepTimer.endsAt.value = null
        SleepTimer.endOfChapter.value = false
        when {
            minutes == SleepTimer.END_OF_CHAPTER -> SleepTimer.endOfChapter.value = true
            minutes > 0 -> {
                val total = minutes * 60_000L
                SleepTimer.endsAt.value = System.currentTimeMillis() + total
                sleepJob = scope.launch {
                    delay(total - 10_000)
                    // 10 s wyciszania, żeby nie wyrwać ze snu
                    for (i in 10 downTo 1) {
                        player.volume = i / 10f
                        delay(1_000)
                    }
                    player.pause()
                    player.volume = 1f
                    SleepTimer.endsAt.value = null
                }
            }
        }
    }

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(SleepTimer.CMD, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == SleepTimer.CMD) {
                setSleep(args.getInt(SleepTimer.ARG_MINUTES, 0))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        // Elementy przychodzące od kontrolera mogą nie mieć URI – odtwarzamy je z requestMetadata.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                if (uri != null) item.buildUpon().setUri(uri).build() else item
            }.toMutableList(),
        )

        // Przycisk "play" na słuchawkach BT / w aucie, gdy aplikacja nie działa.
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val last = App.progress.last()
                ?: return Futures.immediateFailedFuture(IllegalStateException("No recent book"))
            val items = Books.items(last)
            if (items.isEmpty()) {
                return Futures.immediateFailedFuture(IllegalStateException("The recent book has no playable chapters"))
            }
            val idx = last.index.coerceIn(0, items.lastIndex)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(items, idx, last.positionMs),
            )
        }
    }
}
