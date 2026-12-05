package com.podhaven.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.podhaven.app.offline.OfflineReason
import com.podhaven.app.ui.components.Artwork
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.EpisodeRow
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.ScreenHeader
import com.podhaven.app.ui.components.SectionHeader
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon as M3Icon
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.SystemUpdate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenPodcast: (Long) -> Unit, onSearch: () -> Unit, onUnavailable: () -> Unit, onManageShows: () -> Unit,
    onPlaylists: () -> Unit, onOpenPlaylist: (Long) -> Unit,
) {
    val app = LocalApp.current
    val shows by remember { app.db.podcasts().observeAll() }.collectAsState(null)
    val latest by remember { app.db.episodes().observeLatestUnplayed() }.collectAsState(emptyList())
    val inProgress by remember { app.db.episodes().observeInProgress() }.collectAsState(emptyList())
    val offline by app.connectivity.offlineReason.collectAsState()
    val playlists by remember { app.db.playlists().observeAll() }.collectAsState(emptyList())
    var downloadedOnly by remember { mutableStateOf(false) }
    val refreshInfo by remember { WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow("refresh-now") }
        .collectAsState(emptyList())
    val refreshing = refreshInfo.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }

    val isOffline = offline != OfflineReason.NONE
    val withDownloads by remember { app.db.episodes().observeShowsWithDownloads() }.collectAsState(emptyList())
    val showDownloadedOnly = downloadedOnly || isOffline
    val episodes = if (showDownloadedOnly) latest.filter { it.episode.isDownloaded } else latest
    val resume = if (isOffline) inProgress.filter { it.episode.isDownloaded } else inProgress

    ScreenHeader("Library")

    if (shows?.isEmpty() == true) {
        EmptyState(Icons.Rounded.Search, "No shows yet", "Search Apple Podcasts or paste an RSS link to subscribe.") {
            Button(onClick = onSearch, modifier = Modifier.padding(top = 8.dp)) { Text("Find podcasts") }
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { if (!isOffline) app.downloads.refreshNow() },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp + com.podhaven.app.ui.components.LocalBottomInset.current)) {

            if (resume.isNotEmpty()) {
                item { SectionHeader("Continue listening") }
                items(resume.take(3), key = { "r" + it.episode.id }) { EpisodeRow(it, onUnavailable = onUnavailable) }
            }

            item { SectionHeader("Playlists") { androidx.compose.material3.TextButton(onClick = onPlaylists) { Text("All & suggestions") } } }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        androidx.compose.material3.AssistChip(onClick = { onOpenPlaylist(p.id) }, label = { Text(p.name) },
                            leadingIcon = { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.PlaylistPlay, null) })
                    }
                    item { androidx.compose.material3.AssistChip(onClick = onPlaylists, label = { Text("New / suggested") },
                        leadingIcon = { Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, null) }) }
                }
            }

            item { SectionHeader("Your shows") { androidx.compose.material3.TextButton(onClick = onManageShows) { Text("Manage") } } }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Offline: shows with downloads come first; the rest are greyed out.
                    val ordered = if (isOffline) shows.orEmpty().sortedBy { it.id !in withDownloads } else shows.orEmpty()
                    items(ordered, key = { it.id }) { p ->
                        val usable = !isOffline || p.id in withDownloads
                        Column(Modifier.width(112.dp).alpha(if (usable) 1f else 0.35f).clickable {
                            if (usable) onOpenPodcast(p.id) else onUnavailable()
                        }) {
                            Box {
                                Artwork(p.artworkUrl, 112.dp, corner = 14.dp)
                                if (p.autoDownload) {
                                    M3Icon(Icons.Rounded.Star, "Favourite", tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                                }
                            }
                            Text(p.title, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }

            item {
                SectionHeader("Latest episodes") {
                    FilterChip(
                        selected = showDownloadedOnly, enabled = !isOffline,
                        onClick = { downloadedOnly = !downloadedOnly },
                        label = { Text("Downloaded") },
                    )
                }
            }
            if (episodes.isEmpty()) {
                item {
                    Text(
                        if (showDownloadedOnly) "No downloaded episodes. Download some to listen offline." else "You're all caught up.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(episodes, key = { it.episode.id }) { EpisodeRow(it, onUnavailable = onUnavailable) }
        }
    }
}
