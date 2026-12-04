package com.podhaven.app.playback

import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.podhaven.app.PodhavenApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PlayerUiState(
    val episodeId: Long? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** True from the moment play is pressed (even while still buffering): drives the play / pause button. */
    val playWhenReady: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
)

/** UI-side handle on the PlaybackService via a MediaController. */
class PlayerConnection(private val app: PodhavenApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _errors = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Plain-English playback failures, for a snackbar. */
    val errors: kotlinx.coroutines.flow.SharedFlow<String> = _errors

    init {
        scope.launch {
            while (true) {
                controller?.let { publish(it) }
                delay(500)
            }
        }
    }

    private suspend fun get(): MediaController = mutex.withLock {
        controller?.takeIf { it.isConnected } ?: run {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            MediaController.Builder(app, token).buildAsync().await().also { c ->
                c.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = publish(c)
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        _errors.tryEmit(playbackReason(error))
                    }
                })
                controller = c
                publish(c)
            }
        }
    }

    /** Connect early so the mini player shows a session that is already running. */
    fun connect() { scope.launch { runCatching { get() } } }

    private fun publish(c: MediaController) {
        _state.value = PlayerUiState(
            episodeId = c.currentMediaItem?.mediaId?.toLongOrNull(),
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            playWhenReady = c.playWhenReady,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.coerceAtLeast(0),
            speed = c.playbackParameters.speed,
        )
    }

    /** Shows a message in the app (used by the playback service too). */
    fun notify(msg: String) { _errors.tryEmit(msg) }

    /** Offline and not downloaded: say so straight away instead of spinning on a connection that isn't there. */
    private suspend fun blockedOffline(episodeId: Long?): Boolean {
        if (episodeId == null || !app.connectivity.isOffline) return false
        val downloaded = app.db.episodes().get(episodeId)?.isDownloaded == true
        if (!downloaded) notify(OFFLINE_MSG)
        return !downloaded
    }

    fun play(episodeId: Long) = scope.launch {
        if (blockedOffline(episodeId)) return@launch
        val c = get()
        if (c.currentMediaItem?.mediaId == episodeId.toString()) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play(); return@launch
        }
        c.setMediaItem(MediaItem.Builder().setMediaId(episodeId.toString()).build())
        c.prepare()
        c.play()
        publish(c)   // instant feedback: the button flips to pause while it buffers
    }

    /** Plays an episode from a given point (timestamps in show notes, chapters). */
    fun playAt(episodeId: Long, ms: Long) = scope.launch {
        if (blockedOffline(episodeId)) return@launch
        val c = get()
        if (c.currentMediaItem?.mediaId == episodeId.toString()) { c.seekTo(ms); c.play(); return@launch }
        c.setMediaItem(MediaItem.Builder().setMediaId(episodeId.toString()).build(), ms)
        c.prepare()
        c.play()
        publish(c)   // instant feedback: the button flips to pause while it buffers
    }

    fun togglePlay() = scope.launch {
        val c = get()
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) c.pause() else {
            if (blockedOffline(c.currentMediaItem?.mediaId?.toLongOrNull())) return@launch
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun seekTo(ms: Long) = scope.launch { get().seekTo(ms) }
    fun skipBack() = scope.launch { get().seekBack() }
    fun skipForward() = scope.launch { get().seekForward() }

    /** Plays the next queued episode now (current one keeps its saved position). */
    fun next() = scope.launch {
        val id = app.repo.popQueue() ?: return@launch
        play(id)
    }

    fun setSpeed(speed: Float) = scope.launch {
        val c = get()
        c.setPlaybackSpeed(speed)
        c.currentMediaItem?.mediaId?.toLongOrNull()?.let { id ->
            app.db.episodes().get(id)?.let { app.repo.setSpeed(it.podcastId, speed) }
        }
    }
}

internal const val OFFLINE_MSG = "You're offline and this episode isn't downloaded."

/** Plain-English reason for a playback failure. */
internal fun playbackReason(e: androidx.media3.common.PlaybackException): String {
    return "Can't play this episode: " + when (e.errorCode) {
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "couldn't reach the server."
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "the server refused it (link expired, region-locked or removed)."
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "the downloaded file is missing. Download it again."
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "the feed uses an insecure http link."
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "no permission to read the file."
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "the audio format isn't supported."
        else -> "${e.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')}."
    } + " Details are in Settings > Export log."
}
