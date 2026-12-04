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
import androidx.compose.foundation.layout.Box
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
    Tab("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
private fun AppRoot() {
    val app = LocalApp.current
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val offline by app.connectivity.offlineReason.collectAsState()
    val queueSize by app.db.queue().observeIds().collectAsState(emptyList())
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
    val update by app.availableUpdate.collectAsState()
    val prompt by app.showUpdatePrompt.collectAsState()
    if (prompt) update?.let { com.podhaven.app.ui.components.UpdateDialog(it) { app.showUpdatePrompt.value = false } }
    val openPodcast: (Long) -> Unit = { nav.navigate("podcast/$it") }
    // Library is the start screen: always return to its top. Other tabs keep their own scroll/back state.
    val goToTab: (String) -> Unit = { route ->
        if (route == "home") {
            if (!nav.popBackStack("home", inclusive = false)) nav.navigate("home")
        } else nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = { com.podhaven.app.ui.components.AppTopBar(backStack?.id) { goToTab("home") } },
            bottomBar = {
                Column {
                    MiniPlayer(onExpand = { playerOpen = true })
                    androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.primary)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.carbonTwill()) {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = current == tab.route,
                                onClick = { goToTab(tab.route) },
                                icon = {
                                    if (tab.route == "queue" && queueSize.isNotEmpty()) {
                                        BadgedBox(badge = { Badge { Text(if (queueSize.size > 99) "99+" else queueSize.size.toString(), fontSize = 10.sp, lineHeight = 10.sp) } }) { Icon(tab.icon, tab.label) }
                                    } else Icon(tab.icon, tab.label)
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding)) {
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
        }

        AnimatedVisibility(
            visible = playerOpen,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            FullPlayer(onClose = { playerOpen = false })
        }
    }
}
