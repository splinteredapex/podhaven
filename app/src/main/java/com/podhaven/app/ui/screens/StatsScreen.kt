package com.podhaven.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.LocalApp

private fun hours(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "<1 min"
        min < 60 -> "$min min"
        else -> "${min / 60}h ${min % 60}m"
    }
}

/** Lifetime listening: total, time saved by speed + skip silence, and hours per show. */
@Composable
fun StatsScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val stats by app.db.stats().observe().collectAsState(emptyList())
    val total = stats.sumOf { it.listenedMs }
    val saved = stats.sumOf { (it.contentMs - it.listenedMs).coerceAtLeast(0) }
    val top = stats.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1) ?: 1

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Listening stats", style = MaterialTheme.typography.headlineSmall)
        }
        if (stats.isEmpty()) {
            EmptyState(Icons.Rounded.BarChart, "Nothing yet", "Your listening time builds up here as you play episodes.")
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Listened", hours(total), Modifier.weight(1f))
            StatTile("Time saved", hours(saved), Modifier.weight(1f), "speed + skip silence")
        }
        Text("BY SHOW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(stats, key = { it.podcastId }) { s ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        Text(hours(s.listenedMs), style = MaterialTheme.typography.labelLarge)
                    }
                    LinearProgressIndicator(
                        progress = { s.listenedMs / top.toFloat() }, modifier = Modifier.fillMaxWidth(),
                        drawStopIndicator = {},
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, note: String? = null) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
