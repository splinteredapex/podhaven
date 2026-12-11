package com.podhaven.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.podhaven.app.data.prefs.ThemeMode
import com.podhaven.app.ui.components.FullPlayer
import com.podhaven.app.ui.components.carbonTwill
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.MiniPlayer
import com.podhaven.app.ui.components.OfflineBanner
import com.podhaven.app.ui.screens.DownloadsScreen
import com.podhaven.app.ui.screens.HomeScreen
import com.podhaven.app.ui.screens.ManageShowsScreen
import com.podhaven.app.ui.screens.PlaylistScreen
import com.podhaven.app.ui.screens.PlaylistsScreen
import com.podhaven.app.ui.screens.StatsScreen
import com.podhaven.app.ui.screens.PodcastScreen
import com.podhaven.app.ui.screens.QueueScreen
import com.podhaven.app.ui.screens.SearchScreen
import com.podhaven.app.ui.screens.SettingsScreen
import com.podhaven.app.ui.theme.PodhavenTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PodhavenApp
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.player.connect()

        setContent {
            val settings by app.settingsState.collectAsState()
            val dark = settings.theme != ThemeMode.LIGHT &&
                !(settings.theme == ThemeMode.SYSTEM && !androidx.compose.foundation.isSystemInDarkTheme())
            androidx.compose.runtime.LaunchedEffect(Unit) {
                window.attributes = window.attributes.apply {
                    screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
            androidx.compose.runtime.LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                )
            }
            CompositionLocalProvider(LocalApp provides app, com.podhaven.app.ui.components.LocalTopBar provides remember { com.podhaven.app.ui.components.TopBarState() }) {
                PodhavenTheme(settings.theme, runCatching { com.podhaven.app.ui.theme.Accent.valueOf(settings.accent) }.getOrDefault(com.podhaven.app.ui.theme.Accent.TEAL)) { AppRoot() }
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "Library", Icons.Rounded.Home),
    Tab("search", "Discover", Icons.Rounded.Search),
    Tab("queue", "Queue", Icons.AutoMirrored.Rounded.QueueMusic),
    Tab("downloads", "Downloads", Icons.Rounded.DownloadForOffline),
)

@Composable
private fun AppRoot() {
    val app = LocalApp.current
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val offline by app.connectivity.offlineReason.collectAsState()
    val queueSize by remember { app.db.queue().observeIds() }.collectAsState(emptyList())
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    val showMessage: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    val onUnavailable = { showMessage("Not downloaded. Connect to play it.") }
    androidx.compose.runtime.LaunchedEffect(Unit) { app.player.errors.collect { snackbar.showSnackbar(it, withDismissAction = true) } }
    // Check for a new release every time the app is opened or brought back (at most every 2 minutes).
    var lastCheck by remember { mutableStateOf(0L) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        val now = System.currentTimeMillis()
        if (now - lastCheck > 120_000L && !app.connectivity.isOffline) {
            lastCheck = now
            scope.launch {
                val u = com.podhaven.app.util.Updater.check()
                if (u != null && u.versionCode != app.availableUpdate.value?.versionCode) app.showUpdatePrompt.value = true
                app.availableUpdate.value = u
            }
        }
    }
    // Check feeds whenever the app is opened or brought back, so Library isn't stale (throttled, skipped offline).
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        app.downloads.refreshIfStale(app.connectivity.isOffline)
    }
    // Crash last time? Offer the log. Just updated? Show what's new.
    val appPrefs = remember { app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    var lastCrash by remember { mutableStateOf(appPrefs.getString("last_crash", null)) }
    var whatsNew by remember {
        val seen = appPrefs.getString("seen_version", null)
        val now = BuildConfig.VERSION_NAME
        appPrefs.edit().putString("seen_version", now).apply()
        val upgraded = (seen != null && seen != now) || (seen == null && appPrefs.contains("seeded_playlists"))
        mutableStateOf(if (upgraded) com.podhaven.app.util.Changelog.notes[now] else null)
    }
    lastCrash?.let { c ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { appPrefs.edit().remove("last_crash").apply(); lastCrash = null },
            title = { Text("Podhaven closed unexpectedly") },
            text = { Text("It crashed last time ($c). Sharing the log lets me find and fix the cause.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                appPrefs.edit().remove("last_crash").apply(); lastCrash = null
                runCatching { com.podhaven.app.util.AppLog.share(app, BuildConfig.VERSION_NAME) }
            }) { Text("Share log") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { appPrefs.edit().remove("last_crash").apply(); lastCrash = null }) { Text("Not now") } },
        )
    }
    if (lastCrash == null) whatsNew?.let { notes ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { whatsNew = null },
            title = { Text("What's new in ${BuildConfig.VERSION_NAME}") },
            text = { Text(notes, modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { whatsNew = null }) { Text("Nice") } },
        )
    }

    val update by app.availableUpdate.collectAsState()
    val prompt by app.showUpdatePrompt.collectAsState()
    if (prompt) update?.let { com.podhaven.app.ui.components.UpdateDialog(it) { app.showUpdatePrompt.value = false } }
    val openPodcast: (Long) -> Unit = { nav.navigate("podcast/$it") }
    // Library is the start screen: always return to its top. Other tabs keep their own scroll/back state.
    // Every tab tap lands on that tab's main page (never a show or playlist page left open inside it).
    val goToTab: (String) -> Unit = { route ->
        if (!nav.popBackStack("home", inclusive = false)) nav.navigate("home")
        if (route != "home") nav.navigate(route) { launchSingleTop = true }
    }

    // Layout: phones get a bottom bar; wide screens (landscape, tablets) get a side rail;
    // big screens (tablets) also keep the player open in a pane on the right.
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    val wide = conf.screenWidthDp >= 840 || (conf.screenWidthDp >= 600 && conf.screenWidthDp > conf.screenHeightDp)
    val twoPane = conf.screenWidthDp >= 840 && conf.screenHeightDp >= 480
    // Only "is something loaded?" matters here. Reading the full player state (position ticks twice a second)
    // would recompose the whole app while playing, which made Discover sluggish in 1.6.0.
    val hasEpisode by remember { app.player.state.map { it.episodeId != null }.distinctUntilChanged() }.collectAsState(false)
    val showPane = twoPane && hasEpisode

    val badgeIcon: @Composable (Tab) -> Unit = { tab ->
        if (tab.route == "queue" && queueSize.isNotEmpty()) {
            BadgedBox(badge = { Badge { Text(if (queueSize.size > 99) "99+" else queueSize.size.toString(), fontSize = 10.sp, lineHeight = 10.sp) } }) { Icon(tab.icon, tab.label) }
        } else Icon(tab.icon, tab.label)
    }

    var floatingHeight by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { if (wide) SnackbarHost(snackbar) },
            topBar = {
                com.podhaven.app.ui.components.AppTopBar(backStack?.id, onHome = { goToTab("home") }) {
                    BurgerMenu(
                        onSettings = { if (current != "settings") nav.navigate("settings") { launchSingleTop = true } },
                        showMessage = showMessage,
                    )
                }
            },
            bottomBar = {
                if (wide && !showPane) {
                    Column(Modifier.carbonTwill(overlay = true)) { MiniPlayer(onExpand = { playerOpen = true }) }
                }
            },
        ) { padding ->
            // Phones: the mini player and nav pill float over the page, so lists run underneath them
            // and get [LocalBottomInset] of extra room at the end.
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(com.podhaven.app.ui.components.LocalBottomInset provides if (wide) 0.dp else with(density) { floatingHeight.toDp() }) {
            androidx.compose.foundation.layout.Row(
                Modifier.padding(top = padding.calculateTopPadding(), bottom = if (wide) padding.calculateBottomPadding() else 0.dp).fillMaxSize(),
            ) {
                if (wide) {
                    androidx.compose.material3.NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.carbonTwill(overlay = true),
                    ) {
                        TABS.forEach { tab ->
                            androidx.compose.material3.NavigationRailItem(
                                selected = current == tab.route, onClick = { goToTab(tab.route) },
                                icon = { badgeIcon(tab) }, label = { Text(tab.label) },
                                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                            )
                        }
                    }
                    androidx.compose.material3.VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    OfflineBanner(offline)
                        NavHost(nav, startDestination = "home", modifier = Modifier.fillMaxSize()) {
                            composable("home") { HomeScreen(openPodcast, onSearch = { goToTab("search") }, onUnavailable, onManageShows = { nav.navigate("shows") },
                                onPlaylists = { nav.navigate("playlists") }, onOpenPlaylist = { nav.navigate("playlist/$it") }) }
                            composable("playlists") { PlaylistsScreen(onOpen = { nav.navigate("playlist/$it") }, onBack = { nav.popBackStack() }, showMessage) }
                            composable("playlist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                                PlaylistScreen(entry.arguments!!.getLong("id"), onBack = { nav.popBackStack() }, onUnavailable, showMessage)
                            }
                            composable("search") { SearchScreen(openPodcast, showMessage) }
                            composable("queue") { QueueScreen(onUnavailable) }
                            composable("downloads") { DownloadsScreen(onUnavailable) }
                            composable("settings") { SettingsScreen(showMessage, onManageShows = { nav.navigate("shows") }, onStats = { nav.navigate("stats") }) }
                            composable("stats") { StatsScreen(onBack = { nav.popBackStack() }) }
                            composable("shows") { ManageShowsScreen(openPodcast, onBack = { nav.popBackStack() }, showMessage) }
                            composable("podcast/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                                PodcastScreen(entry.arguments!!.getLong("id"), onBack = { nav.popBackStack() }, onUnavailable, showMessage)
                            }
                        }
                }
                if (showPane) {
                    androidx.compose.material3.VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.primary)
                    Box(Modifier.width(400.dp).fillMaxHeight()) { FullPlayer(onClose = {}, embedded = true) }
                }
            }
            }
        }

        if (!wide) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { floatingHeight = it.height }
                    .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                SnackbarHost(snackbar)
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
                Box(
                    Modifier.shadow(10.dp, shape).clip(shape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape),
                ) { MiniPlayer(onExpand = { playerOpen = true }) }
                PillNavBar(current, onSelect = goToTab, icon = { badgeIcon(it) })
            }
        }

        AnimatedVisibility(
            visible = playerOpen && !showPane,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            FullPlayer(onClose = { playerOpen = false })
        }
    }
}

/** Floating pill nav: rounded container inset from the edges; the selected tab gets its own filled pill. */
@Composable
private fun PillNavBar(current: String?, onSelect: (String) -> Unit, icon: @Composable (Tab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth()
                .shadow(12.dp, shape)
                .clip(shape)
                .background(cs.surfaceContainer)
                .border(1.dp, cs.outline, shape)
                .padding(5.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
        ) {
            TABS.forEach { tab ->
                val selected = current == tab.route
                val bg by androidx.compose.animation.animateColorAsState(
                    if (selected) cs.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent, label = "pill")
                val fg by androidx.compose.animation.animateColorAsState(
                    if (selected) cs.primary else cs.onSurfaceVariant, label = "pillText")
                Column(
                    Modifier.weight(1f)
                        .clip(shape)
                        .background(bg)
                        .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.Tab) { onSelect(tab.route) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) {
                        icon(tab)
                        Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

/** Top-right menu: Settings, Check for updates, Report a bug. */
@Composable
private fun BurgerMenu(onSettings: () -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    Box {
        val update by app.availableUpdate.collectAsState()
        androidx.compose.material3.IconButton(onClick = { open = true }) {
            // A dot on the menu when an update is waiting.
            BadgedBox(badge = { if (update != null) Badge() }) { Icon(Icons.Rounded.Menu, "Menu") }
        }
        androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                onClick = { open = false; onSettings() })
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(update?.let { "Install update (${it.versionName})" } ?: "Check for updates",
                    color = if (update != null) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified) },
                leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null) },
                onClick = {
                    open = false
                    if (update != null) app.showUpdatePrompt.value = true
                    else if (app.connectivity.isOffline) showMessage("You're offline. Connect to check for updates.")
                    else scope.launch {
                        val u = com.podhaven.app.util.Updater.check()
                        app.availableUpdate.value = u
                        if (u != null) app.showUpdatePrompt.value = true
                        else showMessage("You're on the latest version (${BuildConfig.VERSION_NAME})")
                    }
                })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Report a bug") }, leadingIcon = { Icon(Icons.Rounded.BugReport, null) },
                onClick = {
                    open = false
                    runCatching { com.podhaven.app.util.AppLog.share(ctx, BuildConfig.VERSION_NAME) }
                        .onFailure { showMessage("Couldn't open the share sheet") }
                })
        }
    }
}
