package com.podhaven.app

import android.app.Application
import com.podhaven.app.data.db.AppDatabase
import com.podhaven.app.data.net.AppleDirectory
import com.podhaven.app.data.net.PodcastDirectory
import com.podhaven.app.data.prefs.AppSettings
import com.podhaven.app.data.prefs.SettingsStore
import com.podhaven.app.data.repo.PodcastRepository
import com.podhaven.app.download.Downloads
import com.podhaven.app.offline.ConnectivityMonitor
import com.podhaven.app.playback.PlayerConnection
import com.podhaven.app.playback.SleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Simple service locator; the app is small enough not to need DI. */
class PodhavenApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var db: AppDatabase; private set
    lateinit var repo: PodcastRepository; private set
    lateinit var settings: SettingsStore; private set
    lateinit var settingsState: StateFlow<AppSettings>; private set
    lateinit var connectivity: ConnectivityMonitor; private set
    lateinit var downloads: Downloads; private set
    lateinit var playlists: com.podhaven.app.data.repo.Playlists; private set
    val directory: PodcastDirectory by lazy { AppleDirectory(java.util.Locale.getDefault().country.ifBlank { "GB" }) }
    val player: PlayerConnection by lazy { PlayerConnection(this) }
    val sleepTimer = SleepTimer()

    /** Id of the episode loaded in the player (set by PlaybackService). */
    val nowPlayingId = MutableStateFlow<Long?>(null)

    /** Live in-app volume (1-100 %). The slider updates this instantly; it is saved to settings when released. */
    val volumePct = MutableStateFlow(100)

    /** Newer release found by the update check, or null. Drives the Library update button. */
    val availableUpdate = MutableStateFlow<com.podhaven.app.util.UpdateInfo?>(null)
    /** True when the update prompt should be shown. */
    val showUpdatePrompt = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()
        com.podhaven.app.util.AppLog.init(this)
        com.podhaven.app.util.AppLog.i("App", "Start v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        db = AppDatabase.build(this)
        repo = PodcastRepository(db)
        playlists = com.podhaven.app.data.repo.Playlists(db)
        settings = SettingsStore(this)
        val initial = runBlocking { settings.current() }
        settingsState = settings.flow.stateIn(appScope, SharingStarted.Eagerly, initial)
        volumePct.value = initial.playerVolume
        connectivity = ConnectivityMonitor(
            this,
            settingsState.map { it.forceOffline }.stateIn(appScope, SharingStarted.Eagerly, initial.forceOffline),
            appScope,
        )
        downloads = Downloads(this, db, settings, nowPlayingId)

        appScope.launch {
            val prefs = getSharedPreferences("app", MODE_PRIVATE)
            db.podcasts().deleteStalePreviews(System.currentTimeMillis() - 86_400_000L)
            if (playlists.seedDefaults(prefs.getBoolean("seeded_playlists", false))) prefs.edit().putBoolean("seeded_playlists", true).apply()
        }
        appScope.launch {
            downloads.resumePending()
            settingsState.map { it.refreshHours }.distinctUntilChanged().collect { downloads.schedulePeriodicRefresh(it) }
        }
    }
}
