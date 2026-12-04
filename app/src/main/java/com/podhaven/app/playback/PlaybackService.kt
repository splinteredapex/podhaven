package com.podhaven.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.podhaven.app.data.net.Patreon
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.podhaven.app.MainActivity
import com.podhaven.app.PodhavenApp
import com.podhaven.app.R
import com.podhaven.app.data.prefs.AppSettings
import com.podhaven.app.widget.PlayerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {
    private var linkRetriedFor: Long? = null
    private val shake by lazy {
        ShakeDetector(this) {
            app.sleepTimer.extend(10)
            player.volume = Volume.gain(app.volumePct.value)
            buzz()
        }
    }

    private fun buzz() = runCatching {
        val v = if (android.os.Build.VERSION.SDK_INT >= 31)
            getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(android.os.Vibrator::class.java)
        v.vibrate(android.os.VibrationEffect.createOneShot(120, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private val app get() = application as PodhavenApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private var enhancer: LoudnessEnhancer? = null
    private var tickJob: Job? = null
    private var currentId: Long? = null
    private var markedPlayed = false

    override fun onCreate() {
        super.onCreate()
        val s = app.settingsState.value

        val dataSource = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(com.podhaven.app.data.net.Http.client))
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    dataSource,
                    // Lets resume positions work instantly in MP3s with no seek table (common in podcasts).
                    androidx.media3.extractor.DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
                ).setLoadErrorHandlingPolicy(QuickGiveUpPolicy),
            )
            // Start after 1 s of audio instead of 2.5 s; speech streams don't need a bigger cushion.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 120_000, 1_000, 2_000)
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(s.skipBackSec * 1000L)
            .setSeekForwardIncrementMs(s.skipForwardSec * 1000L)
            .build()
        player.skipSilenceEnabled = s.skipSilence
        player.addListener(listener)

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        @Suppress("DEPRECATION")
        session = MediaLibrarySession.Builder(this, player, callback)
            .setSessionActivity(openApp)
            .setCustomLayout(
                ImmutableList.of(
                    CommandButton.Builder()
                        .setPlayerCommand(Player.COMMAND_SEEK_BACK)
                        .setIconResId(R.drawable.ic_w_back)
                        .setDisplayName("Back ${s.skipBackSec}s")
                        .build(),
                    CommandButton.Builder()
                        .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                        .setIconResId(R.drawable.ic_w_fwd)
                        .setDisplayName("Forward ${s.skipForwardSec}s")
                        .build(),
                ),
            )
            .build()

        // React to settings changes while running.
        scope.launch {
            app.settingsState.map { it.skipSilence }.distinctUntilChanged().collect { player.skipSilenceEnabled = showSkipSilence ?: it }
        }
        scope.launch {
            app.settingsState.map { it.volumeBoost }.distinctUntilChanged().collect { applyBoost(it) }
        }
        // Went offline mid-stream: if it's already stalled, pause now; otherwise it plays what's buffered, then pauses.
        scope.launch {
            app.connectivity.offlineReason.collect { if (player.playbackState == Player.STATE_BUFFERING) pauseIfStreamingOffline() }
        }
        scope.launch { app.volumePct.collect { if (app.sleepTimer.state.value !is SleepState.At) player.volume = Volume.gain(it) } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        shake.stop()
        savePosition()
        enhancer?.release()
        session.release()
        player.release()
        scope.cancel()
        app.nowPlayingId.value = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ player events

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            flushStats()
            val id = mediaItem?.mediaId?.toLongOrNull()
            currentId = id
            markedPlayed = false
            app.nowPlayingId.value = id
            if (id != null) scope.launch {
                app.repo.removeFromQueue(id)
                val item = app.db.episodes().getWithPodcast(id) ?: return@launch
                player.setPlaybackSpeed(item.podcastSpeed)
                // Per-show settings: skip silence override, intro / outro skip.
                val show = app.db.podcasts().get(item.episode.podcastId)
                showSkipSilence = show?.skipSilence
                player.skipSilenceEnabled = showSkipSilence ?: app.settingsState.value.skipSilence
                introSkipMs = (show?.introSkipSec ?: 0) * 1000L
                outroSkipMs = (show?.outroSkipSec ?: 0) * 1000L
                outroDone = false
                if (introSkipMs > 0 && player.currentPosition < introSkipMs) player.seekTo(introSkipMs)
            }
            updateWidget()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startTicking() else { tickJob?.cancel(); savePosition(); flushStats() }
            updateWidget()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) onEpisodeEnded()
            if (state == Player.STATE_BUFFERING) pauseIfStreamingOffline()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            applyBoost(app.settingsState.value.volumeBoost)
        }

        override fun onPlayerError(error: PlaybackException) {
            savePosition()
            // Network errors: check whether the connection itself is dead, so the app switches to downloads.
            if (error.errorCode in 2000..2999) app.connectivity.checkReachable()
            com.podhaven.app.util.AppLog.e("Playback",
                "Error ${error.errorCodeName} on #$currentId ${com.podhaven.app.util.AppLog.url(player.currentMediaItem?.localConfiguration?.uri?.toString())}", error)
            // Expired signed link (Patreon etc.): refresh the feed once and resume from the same spot.
            val id = currentId ?: return
            val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: return
            if (!Patreon.isExpiredLink(code) || linkRetriedFor == id || app.connectivity.isOffline) return
            linkRetriedFor = id
            val pos = player.currentPosition
            scope.launch {
                val ep = app.db.episodes().get(id) ?: return@launch
                runCatching { app.db.podcasts().get(ep.podcastId)?.let { app.repo.refresh(it, force = true) } }
                val item = app.db.episodes().getWithPodcast(id) ?: return@launch
                player.setMediaItem(MediaItems.episode(item), pos)
                player.prepare()
                player.play()
            }
        }
    }

    /** Streaming and the connection is gone: pause with a clear message instead of buffering forever. */
    private fun pauseIfStreamingOffline() {
        val uri = player.currentMediaItem?.localConfiguration?.uri ?: return
        if (uri.scheme == "file" || !app.connectivity.isOffline || !player.playWhenReady) return
        player.pause()
        app.player.notify("Connection lost, so this streamed episode is paused. Downloaded episodes still play.")
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = scope.launch {
            var n = 0
            var lastPos = player.currentPosition
            while (isActive) {
                delay(1000)
                checkSleepTimer()
                checkOutro()
                // Listening stats: real seconds vs episode seconds covered (seeks > 5 s are ignored).
                val pos = player.currentPosition
                val moved = pos - lastPos
                lastPos = pos
                if (player.isPlaying) { statWall += 1000; if (moved in 1..5_000) statContent += moved }
                if (++n % 5 == 0) { savePosition(); flushStats() }   // resume safety: persist every 5 s
                checkPlayedThreshold()
            }
        }
    }

    private var showSkipSilence: Boolean? = null
    private var introSkipMs = 0L
    private var outroSkipMs = 0L
    private var outroDone = false

    /** Treats the last N seconds (show's outro setting) as the end of the episode. */
    private fun checkOutro() {
        if (outroSkipMs <= 0 || outroDone) return
        val dur = player.duration
        if (dur == C.TIME_UNSET || dur <= outroSkipMs * 2) return
        if (player.currentPosition >= dur - outroSkipMs) {
            outroDone = true
            com.podhaven.app.util.AppLog.i("Playback", "Outro skip on #$currentId")
            player.pause()
            onEpisodeEnded()
        }
    }

    private var statWall = 0L
    private var statContent = 0L

    private fun flushStats() {
        val id = currentId ?: return
        val w = statWall; val c = statContent
        if (w == 0L) return
        statWall = 0; statContent = 0
        app.appScope.launch {
            val e = app.db.episodes().getWithPodcast(id) ?: return@launch
            app.db.stats().add(e.episode.podcastId, e.podcastTitle, w, c.coerceAtLeast(0))
        }
    }

    private fun savePosition() {
        val id = currentId ?: return
        val pos = player.currentPosition
        val dur = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        app.appScope.launch { app.db.episodes().savePosition(id, pos, dur) }
    }

    /** Mark played at 95%. */
    private fun checkPlayedThreshold() {
        val id = currentId ?: return
        val dur = player.duration
        if (markedPlayed || dur == C.TIME_UNSET || dur <= 0) return
        if (player.currentPosition >= dur * 0.95) {
            markedPlayed = true
            app.appScope.launch { app.db.episodes().setPlayed(id, true) }
        }
    }

    private fun onEpisodeEnded() {
        val id = currentId
        val sleepAtEnd = app.sleepTimer.state.value == SleepState.EndOfEpisode
        scope.launch {
            if (id != null) app.repo.setPlayed(id, true)
            app.downloads.applyStorageRules()
            if (sleepAtEnd) { app.sleepTimer.cancel(); return@launch }
            if (!app.settingsState.value.autoPlayQueue) return@launch
            // Offline: skip past queued episodes that aren't downloaded (they stay in the queue for later).
            val ids = app.db.queue().ids()
            val next = ids.firstOrNull { qid ->
                !app.connectivity.isOffline || app.db.episodes().get(qid)?.isDownloaded == true
            } ?: return@launch
            app.repo.removeFromQueue(next)
            val item = app.db.episodes().getWithPodcast(next) ?: return@launch
            player.setMediaItem(MediaItems.episode(item), item.episode.positionMs)
            player.prepare()
            player.play()
        }
    }

    private fun checkSleepTimer() {
        val st = app.sleepTimer.state.value as? SleepState.At
        val base = Volume.gain(app.volumePct.value)
        if (st == null) { shake.stop(); if (player.volume != base) player.volume = base; return }
        val left = st.endsAtMs - System.currentTimeMillis()
        when {
            left <= 0 -> { shake.stop(); player.pause(); player.volume = base; app.sleepTimer.cancel() }
            // Last minute: gentle fade, and listen for a shake to add 10 minutes.
            left < 60_000 -> {
                if (player.isPlaying) shake.start()
                player.volume = base * (left / 60_000f).coerceIn(0.05f, 1f)
            }
            else -> { shake.stop(); if (player.volume != base) player.volume = base }
        }
    }

    private fun applyBoost(on: Boolean) {
        enhancer?.release(); enhancer = null
        if (!on) return
        val sid = player.audioSessionId
        if (sid == C.AUDIO_SESSION_ID_UNSET) return
        enhancer = runCatching {
            LoudnessEnhancer(sid).apply { setTargetGain(900); enabled = true }
        }.getOrNull()
    }

    private fun updateWidget() {
        val item = player.currentMediaItem
        PlayerWidget.update(
            this,
            title = item?.mediaMetadata?.title?.toString(),
            show = item?.mediaMetadata?.artist?.toString(),
            artUri = item?.mediaMetadata?.artworkUri?.toString(),
            playing = player.isPlaying,
        )
    }

    // ------------------------------------------------------------------ session / Android Auto

    private val callback = object : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            com.google.common.util.concurrent.Futures.immediateFuture(
                LibraryResult.ofItem(MediaItems.folder(MediaItems.ROOT, "Podhaven"), params),
            )

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val items: List<MediaItem> = when (parentId) {
                MediaItems.ROOT -> listOf(
                    MediaItems.folder(MediaItems.QUEUE, "Up next"),
                    MediaItems.folder(MediaItems.RECENT, "Continue listening"),
                    MediaItems.folder(MediaItems.DOWNLOADS, "Downloads"),
                )
                MediaItems.QUEUE -> app.db.queue().list().map(MediaItems::episode)
                MediaItems.RECENT -> app.db.episodes().recent().map(MediaItems::episode)
                MediaItems.DOWNLOADS -> app.db.episodes().downloadedWithPodcast().map(MediaItems::episode)
                else -> emptyList()
            }
            LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future<LibraryResult<MediaItem>> {
            val e = mediaId.toLongOrNull()?.let { app.db.episodes().getWithPodcast(it) }
            if (e != null) LibraryResult.ofItem(MediaItems.episode(e), null)
            else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            resolve(mediaItems).toMutableList()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val resolved = resolve(mediaItems)
            val idx = if (startIndex == C.INDEX_UNSET) 0 else startIndex
            var pos = startPositionMs
            if (pos == C.TIME_UNSET) {
                val ep = resolved.getOrNull(idx)?.mediaId?.toLongOrNull()?.let { app.db.episodes().get(it) }
                pos = if (ep != null && !ep.played) ep.positionMs else 0
            }
            MediaSession.MediaItemsWithStartPosition(resolved, idx, pos)
        }

        /** Bluetooth/headset "play" when the app isn't running resumes the last episode. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val off = app.connectivity.isOffline
            val last = app.db.episodes().recent().firstOrNull { !it.episode.played && (!off || it.episode.isDownloaded) }
                ?: app.db.queue().list().firstOrNull { !off || it.episode.isDownloaded }
                ?: throw UnsupportedOperationException("Nothing to resume")
            MediaSession.MediaItemsWithStartPosition(listOf(MediaItems.episode(last)), 0, last.episode.positionMs)
        }

        private suspend fun resolve(items: List<MediaItem>): List<MediaItem> = items.mapNotNull { item ->
            val id = item.mediaId.toLongOrNull() ?: return@mapNotNull null
            app.db.episodes().getWithPodcast(id)?.let(MediaItems::episode)
        }
    }
}

/** Retries a failed stream 3 times, 1 s apart, then reports the error (default can keep retrying for minutes). */
private object QuickGiveUpPolicy : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(3) {
    override fun getRetryDelayMsFor(info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val base = super.getRetryDelayMsFor(info)
        return if (base == androidx.media3.common.C.TIME_UNSET) base else 1_000
    }
}
