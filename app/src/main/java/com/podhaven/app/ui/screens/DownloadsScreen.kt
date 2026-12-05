package com.podhaven.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.db.DownloadState
import com.podhaven.app.ui.Format
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.EpisodeRow
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.ScreenHeader
import com.podhaven.app.ui.components.SectionHeader
import kotlinx.coroutines.launch

@Composable
fun DownloadsScreen(onUnavailable: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val all by remember { app.db.episodes().observeDownloads() }.collectAsState(emptyList())
    val settings by app.settingsState.collectAsState()
    val active = all.filter { it.episode.downloadState != DownloadState.DONE }
    val done = all.filter { it.episode.downloadState == DownloadState.DONE }
    val used = done.sumOf { it.episode.fileSize }
    val cap = settings.storageCapMb.toLong() * 1024 * 1024

    ScreenHeader("Downloads")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp + com.podhaven.app.ui.components.LocalBottomInset.current)) {
        item {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (cap > 0) "${Format.bytes(used)} of ${Format.bytes(cap)} used" else "${Format.bytes(used)} used", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    if (done.any { it.episode.played }) {
                        TextButton(onClick = {
                            scope.launch { done.filter { it.episode.played }.forEach { app.downloads.delete(it.episode.id) } }
                        }) { Text("Delete played") }
                    }
                }
                LinearProgressIndicator(
                    progress = { if (cap > 0) (used.toFloat() / cap).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    drawStopIndicator = {},
                )
            }
        }
        if (all.isEmpty()) {
            item {
                EmptyState(Icons.Rounded.DownloadForOffline, "Nothing downloaded",
                    "Tap the download icon on any episode, or star a show as a favourite to auto-download new episodes.")
            }
        }
        if (active.isNotEmpty()) {
            item { SectionHeader("In progress") }
            items(active, key = { "a" + it.episode.id }) { EpisodeRow(it, onUnavailable = onUnavailable) }
        }
        if (done.isNotEmpty()) {
            item { SectionHeader("Ready offline") }
            items(done, key = { it.episode.id }) { EpisodeRow(it, onUnavailable = onUnavailable) }
        }
    }
}
