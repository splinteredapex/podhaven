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
class PodhavenApp : Application(), coil3.SingletonImageLoader.Factory {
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
    val night by lazy { com.podhaven.app.util.NightMode(this) }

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
        // Crash capture: write the stack trace to the log and remember it, so the next launch can offer to share it.
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                com.podhaven.app.util.AppLog.e("Crash", "Uncaught on thread ${t.name}", e)
                getSharedPreferences("app", MODE_PRIVATE).edit()
                    .putString("last_crash", "${e.javaClass.simpleName}: ${e.message ?: ""}".take(300)).commit()
            }
            previousHandler?.uncaughtException(t, e)
        }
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
        com.podhaven.app.data.net.Http.onConnectionFailure = { connectivity.checkReachable() }
        downloads = Downloads(this, db, settings, nowPlayingId)
        night.start()

        appScope.launch {
            val prefs = getSharedPreferences("app", MODE_PRIVATE)
            db.podcasts().deleteStalePreviews(System.currentTimeMillis() - 86_400_000L)
            cleanUpStorage()
            if (playlists.seedDefaults(prefs.getBoolean("seeded_playlists", false))) prefs.edit().putBoolean("seeded_playlists", true).apply()
        }
        appScope.launch {
            downloads.resumePending()
            settingsState.map { it.refreshHours }.distinctUntilChanged().collect { downloads.schedulePeriodicRefresh(it) }
        }
    }

    /** Artwork: 15 % of RAM in memory, 80 MB on disk, fetched through the app's HTTP client. */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context)
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(okio.Path.Companion.run { cacheDir.resolve("artwork").absolutePath.toPath() })
                    .maxSizeBytes(80L * 1024 * 1024).build()
            }
            .components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = {
                    com.podhaven.app.data.net.Http.client.newBuilder()
                        .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 12 })
                        .build()
                }))
            }
            .eventListener(ArtworkTimingListener)
            .build()

    /** Removes leftovers: downloaded files no episode points to, old update APKs, old log exports. */
    private suspend fun cleanUpStorage() = runCatching {
        val keep = db.episodes().allDownloaded().mapNotNull { it.localPath }.toSet()
        var freed = 0L
        downloads.dir.listFiles()?.forEach { f ->
            if (f.absolutePath !in keep && !f.name.endsWith(".part")) { freed += f.length(); f.delete() }
        }
        java.io.File(cacheDir, "updates").listFiles()?.forEach { freed += it.length(); it.delete() }
        if (freed > 0) com.podhaven.app.util.AppLog.i("Storage", "Cleaned ${freed / 1024} KB of leftovers")
    }
}

/** Logs artwork loads that fail or take over 3 s, so slow-image reports can be diagnosed from the log. */
private object ArtworkTimingListener : coil3.EventListener() {
    private val started = java.util.concurrent.ConcurrentHashMap<coil3.request.ImageRequest, Long>()
    override fun onStart(request: coil3.request.ImageRequest) { started[request] = System.currentTimeMillis() }
    override fun onSuccess(request: coil3.request.ImageRequest, result: coil3.request.SuccessResult) {
        val ms = started.remove(request)?.let { System.currentTimeMillis() - it } ?: return
        if (ms > 3_000) com.podhaven.app.util.AppLog.w("Artwork", "Slow ${ms} ms (${result.dataSource}) ${com.podhaven.app.util.AppLog.url(request.data.toString())}")
    }
    override fun onError(request: coil3.request.ImageRequest, result: coil3.request.ErrorResult) {
        started.remove(request)
        com.podhaven.app.util.AppLog.w("Artwork", "Failed ${com.podhaven.app.util.AppLog.url(request.data.toString())}", result.throwable)
    }
    override fun onCancel(request: coil3.request.ImageRequest) { started.remove(request) }
}
