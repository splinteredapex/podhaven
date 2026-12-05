package com.podhaven.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.offline.OfflineReason
import com.podhaven.app.ui.Format
import com.podhaven.app.ui.components.Artwork
import com.podhaven.app.ui.components.EpisodeRow
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.ScreenHeader
import kotlinx.coroutines.launch

@Composable
fun PodcastScreen(podcastId: Long, onBack: () -> Unit, onUnavailable: () -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val podcast by remember(podcastId) { app.db.podcasts().observe(podcastId) }.collectAsState(null)
    val offline by app.connectivity.offlineReason.collectAsState()
    val settings by app.settingsState.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var keepMenu by remember { mutableStateOf(false) }
    var confirmUnsub by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var hidePlayed by remember { mutableStateOf(false) }
    // Paged: load 20 episodes, then 20 more each time you near the bottom. Big back catalogues stay fast.
    val downloadedOnly = offline != OfflineReason.NONE
    var limit by remember(podcastId, hidePlayed, downloadedOnly) { mutableStateOf(PAGE) }
    val shown by remember(podcastId, hidePlayed, downloadedOnly, limit) {
        app.db.episodes().observeForPodcast(podcastId, hidePlayed, downloadedOnly, limit)
    }.collectAsState(null)
    val matching by remember(podcastId, hidePlayed, downloadedOnly) {
        app.db.episodes().observeCountForPodcast(podcastId, hidePlayed, downloadedOnly)
    }.collectAsState(0)
    val total by remember(podcastId) { app.db.episodes().observeTotalForPodcast(podcastId) }.collectAsState(0)
    // Keep showing the previous page while the next one loads, so the list never blanks.
    var lastShown by remember(podcastId) { mutableStateOf(emptyList<com.podhaven.app.data.db.EpisodeWithPodcast>()) }
    shown?.let { lastShown = it }
    val rows = shown ?: lastShown
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val nearEnd by remember {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
        }
    }
    androidx.compose.runtime.LaunchedEffect(nearEnd, rows.size, matching) {
        if (nearEnd && rows.size >= limit && limit < matching) limit += PAGE
    }
    val p = podcast ?: return

    ScreenHeader(p.title, onBack = onBack) {
                IconButton(enabled = offline == OfflineReason.NONE, onClick = {
                    scope.launch {
                        runCatching { app.repo.refresh(p, force = true) }.onFailure { showMessage("Refresh failed") }
                    }
                }) { Icon(Icons.Rounded.Refresh, "Refresh") }
                androidx.compose.foundation.layout.Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Mark all as played") }, leadingIcon = { Icon(Icons.Rounded.DoneAll, null) },
                            onClick = { menu = false; scope.launch { app.repo.markAllPlayed(p.id) } })
                    }
                }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp + com.podhaven.app.ui.components.LocalBottomInset.current)) {
        item {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(p.artworkUrl, 120.dp, corner = 16.dp)
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(p.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(p.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    if (com.podhaven.app.data.net.Patreon.isPatreon(p.feedUrl)) com.podhaven.app.ui.components.PatreonTag()
                    Text("$total episodes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)) {
                        if (p.subscribed) {
                            androidx.compose.material3.Button(onClick = { confirmUnsub = true }) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Subscribed")
                            }
                        } else {
                            androidx.compose.material3.OutlinedButton(onClick = {
                                scope.launch { app.repo.setSubscribed(p.id, true); showMessage("Subscribed to ${p.title}") }
                            }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Subscribe") }
                        }
                        androidx.compose.material3.FilledIconToggleButton(
                            checked = p.autoDownload,
                            onCheckedChange = { on -> scope.launch {
                                app.repo.setAutoDownload(p.id, on)
                                if (on) { app.downloads.refreshNow(); showMessage("★ Favourite: new episodes will auto-download") }
                                else showMessage("Removed from favourites")
                            } },
                        ) { Icon(if (p.autoDownload) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (p.autoDownload) "Favourite (on)" else "Favourite (off)") }
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.foundation.layout.Box {
                    FilterChip(selected = p.playbackSpeed != 1f, onClick = { speedMenu = true },
                        label = { Text(Format.speed(p.playbackSpeed)) },
                        leadingIcon = { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)) })
                    DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                        listOf(0.8f, 1f, 1.1f, 1.2f, 1.3f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { s ->
                            DropdownMenuItem(text = { Text(Format.speed(s)) }, onClick = { speedMenu = false; scope.launch { app.repo.setSpeed(p.id, s) } })
                        }
                    }
                }
                FilterChip(selected = p.skipSilence != null || p.introSkipSec > 0 || p.outroSkipSec > 0,
                    onClick = { showSettings = true }, label = { Text("Show settings") },
                    leadingIcon = { Icon(androidx.compose.material.icons.Icons.Rounded.Tune, null, Modifier.size(18.dp)) })
                androidx.compose.foundation.layout.Box {
                    FilterChip(selected = p.keepLatest != null, onClick = { keepMenu = true },
                        label = { Text("Keep ${p.keepLatest ?: settings.keepLatestPerShow}") })
                    DropdownMenu(keepMenu, onDismissRequest = { keepMenu = false }) {
                        DropdownMenuItem(text = { Text("Use default (${settings.keepLatestPerShow})") },
                            onClick = { keepMenu = false; scope.launch { app.repo.setKeepLatest(p.id, null) } })
                        listOf(1, 2, 3, 5, 10, 25).forEach { n ->
                            DropdownMenuItem(text = { Text("Keep latest $n") },
                                onClick = { keepMenu = false; scope.launch { app.repo.setKeepLatest(p.id, n) } })
                        }
                    }
                }
            }
        }
        if (p.description.isNotBlank()) {
            item {
                Text(Format.plain(p.description), style = MaterialTheme.typography.bodySmall, maxLines = 4,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        item(key = "episodes-header") {
            Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Episodes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                FilterChip(selected = hidePlayed, onClick = { hidePlayed = !hidePlayed }, label = { Text("Hide played") })
            }
        }
        items(rows, key = { it.episode.id }, contentType = { "episode" }) { EpisodeRow(it, showPodcast = false, onUnavailable = onUnavailable) }
        if (rows.isEmpty() && shown != null) item(key = "empty") {
            Text(
                when {
                    downloadedOnly -> "You're offline and nothing from this show is downloaded. Connect to see and play its episodes."
                    hidePlayed -> "No unplayed episodes."
                    else -> "No episodes yet."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        if (rows.size < matching) item(key = "more") {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
    }

    if (showSettings) ShowSettingsDialog(p, onDismiss = { showSettings = false }) { skip, intro, outro ->
        showSettings = false
        scope.launch { app.repo.setShowPlayback(p.id, skip, intro, outro); showMessage("Saved. Applies from the next episode you start.") }
    }

    if (confirmUnsub) {
        AlertDialog(
            onDismissRequest = { confirmUnsub = false },
            title = { Text("Unsubscribe from ${p.title}?") },
            text = { Text("Its downloaded episodes will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnsub = false
                    scope.launch {
                        app.db.episodes().downloadedFor(p.id).forEach { app.downloads.delete(it.id) }
                        app.repo.setSubscribed(p.id, false)
                        showMessage("Unsubscribed from ${p.title}")
                    }
                }) { Text("Unsubscribe") }
            },
            dismissButton = { TextButton(onClick = { confirmUnsub = false }) { Text("Cancel") } },
        )
    }
}

private const val PAGE = 20

private val SKIP_SECS = listOf(0, 10, 15, 20, 30, 45, 60, 90, 120)

/** Per-show playback: skip silence override and intro / outro skip. Speed is the chip beside it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ShowSettingsDialog(p: com.podhaven.app.data.db.Podcast, onDismiss: () -> Unit, onSave: (Boolean?, Int, Int) -> Unit) {
    var skip by remember { mutableStateOf(p.skipSilence) }
    var intro by remember { mutableStateOf(p.introSkipSec) }
    var outro by remember { mutableStateOf(p.outroSkipSec) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings for this show") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Skip silence", style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "App default", true to "On", false to "Off").forEach { (v, l) ->
                        FilterChip(selected = skip == v, onClick = { skip = v }, label = { Text(l) })
                    }
                }
                Text("Skip intro (start of each episode)", style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SKIP_SECS.forEach { v -> FilterChip(selected = intro == v, onClick = { intro = v }, label = { Text(if (v == 0) "Off" else "${v}s") }) }
                }
                Text("Skip outro (end of each episode)", style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SKIP_SECS.forEach { v -> FilterChip(selected = outro == v, onClick = { outro = v }, label = { Text(if (v == 0) "Off" else "${v}s") }) }
                }
                Text("Speed is set with the speed chip on the show page.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(skip, intro, outro) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
