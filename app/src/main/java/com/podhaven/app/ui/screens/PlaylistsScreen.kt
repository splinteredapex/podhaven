package com.podhaven.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.podhaven.app.data.db.SmartPlaylist
import com.podhaven.app.data.repo.PlaylistSort
import com.podhaven.app.data.repo.Suggestion
import com.podhaven.app.ui.Format
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.EpisodeRow
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.SectionHeader
import kotlinx.coroutines.launch

/** Saved smart playlists plus suggestions built from your shows. */
@Composable
fun PlaylistsScreen(onOpen: (Long) -> Unit, onBack: () -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val saved by app.db.playlists().observeAll().collectAsState(emptyList())
    val shows by app.db.podcasts().observeAll().collectAsState(emptyList())
    val titles = shows.associate { it.id to it.title }
    var suggestions by remember { mutableStateOf<List<Suggestion>?>(null) }
    var editing by remember { mutableStateOf<SmartPlaylist?>(null) }
    LaunchedEffect(saved.size, shows.size) { suggestions = app.playlists.suggestions() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text("Playlists", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { editing = SmartPlaylist(name = "") }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("New")
                }
            }
        }
        item {
            Text("Smart playlists fill themselves from rules and stay up to date as new episodes arrive.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        item { SectionHeader("Your playlists") }
        if (saved.isEmpty()) item {
            Text("None yet. Save a suggestion below or tap New.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(saved, key = { "p" + it.id }) { p ->
            val eps by remember(p) { app.playlists.matches(p) }.collectAsState(emptyList())
            PlaylistRow(p.name, app.playlists.describe(p, titles), eps.size, eps.sumOf { app.repo.remainingMs(it) }) { onOpen(p.id) }
        }
        item {
            SectionHeader("Suggested for you") {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(end = 12.dp))
            }
        }
        when {
            suggestions == null -> item { Text("Looking at your shows…", modifier = Modifier.padding(horizontal = 16.dp)) }
            suggestions!!.isEmpty() -> item {
                Text("No new ideas right now. Follow more shows or star some favourites.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
            else -> items(suggestions!!, key = { "s" + it.playlist.name }) { s ->
                val eps by remember(s) { app.playlists.matches(s.playlist) }.collectAsState(emptyList())
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(s.playlist.name, style = MaterialTheme.typography.titleMedium)
                        Text(s.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${eps.size} episodes · ${Format.duration(eps.sumOf { app.repo.remainingMs(it) })}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            FilledTonalButton(onClick = {
                                scope.launch {
                                    app.repo.playAll(eps.map { it.episode.id })?.let { app.player.play(it) }
                                    showMessage("Playing ${s.playlist.name}")
                                }
                            }) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Play") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val id = app.db.playlists().insert(s.playlist.copy(id = 0, createdAt = System.currentTimeMillis()))
                                    showMessage("Saved ${s.playlist.name}"); onOpen(id)
                                }
                            }) { Text("Save") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { p -> PlaylistEditor(p, onDismiss = { editing = null }) { saved ->
        editing = null
        scope.launch { val id = app.db.playlists().insert(saved); onOpen(id) }
    } }
}

@Composable
private fun PlaylistRow(name: String, rules: String, count: Int, ms: Long, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(rules, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("$count · ${Format.duration(ms).ifBlank { "0 min" }}", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One playlist: its live episodes, with Play all / Add to queue / Edit / Delete. */
@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit, onUnavailable: () -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val p by remember(id) { app.db.playlists().observe(id) }.collectAsState(null)
    val shows by app.db.podcasts().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pl = p ?: return
    val eps by remember(pl) { app.playlists.matches(pl) }.collectAsState(emptyList())

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { editing = true }) { Icon(Icons.Rounded.Edit, "Edit rules") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete playlist") }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pl.name, style = MaterialTheme.typography.headlineSmall)
                Text(app.playlists.describe(pl, shows.associate { it.id to it.title }), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${eps.size} episodes · ${Format.duration(eps.sumOf { app.repo.remainingMs(it) }).ifBlank { "0 min" }}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    Button(enabled = eps.isNotEmpty(), onClick = {
                        scope.launch { app.repo.playAll(eps.map { it.episode.id })?.let { app.player.play(it) } }
                    }) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Play all") }
                    OutlinedButton(enabled = eps.isNotEmpty(), onClick = {
                        scope.launch { app.repo.addAllToQueue(eps.map { it.episode.id }); showMessage("Added ${eps.size} to queue") }
                    }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add to queue") }
                }
            }
        }
        if (eps.isEmpty()) item {
            EmptyState(Icons.AutoMirrored.Rounded.PlaylistPlay, "Nothing matches right now", "New episodes appear here automatically when they fit the rules.")
        }
        items(eps, key = { it.episode.id }) { EpisodeRow(it, onUnavailable = onUnavailable) }
    }

    if (editing) PlaylistEditor(pl, onDismiss = { editing = false }) { updated ->
        editing = false; scope.launch { app.db.playlists().update(updated) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${pl.name}?") },
        text = { Text("Only the playlist is removed. Episodes and downloads stay.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { app.db.playlists().delete(pl.id); onBack() } }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

private val LENGTHS = listOf(0, 15, 30, 45, 60, 90)
private val AGES = listOf(0, 1, 7, 14, 30, 90)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistEditor(initial: SmartPlaylist, onDismiss: () -> Unit, onSave: (SmartPlaylist) -> Unit) {
    val app = LocalApp.current
    val shows by app.db.podcasts().observeAll().collectAsState(emptyList())
    var p by remember { mutableStateOf(initial) }
    val chosen = p.showIds.toSet()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (initial.id == 0L) "New playlist" else "Edit playlist", style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(enabled = p.name.isNotBlank(), onClick = { onSave(p.copy(name = p.name.trim())) }) { Text("Save") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(p.name, { p = p.copy(name = it) }, label = { Text("Name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Label("Episodes")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(p.unplayedOnly, { p = p.copy(unplayedOnly = !p.unplayedOnly) }, { Text("Unplayed only") })
                        FilterChip(p.favouritesOnly, { p = p.copy(favouritesOnly = !p.favouritesOnly) }, { Text("★ Favourites only") })
                        FilterChip(p.downloadedOnly, { p = p.copy(downloadedOnly = !p.downloadedOnly) }, { Text("Downloaded only") })
                    }
                    Label("Shorter than")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LENGTHS.forEach { m -> FilterChip(p.maxMinutes == m, { p = p.copy(maxMinutes = m) }, { Text(if (m == 0) "Any" else "$m min") }) }
                    }
                    Label("Longer than")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LENGTHS.forEach { m -> FilterChip(p.minMinutes == m, { p = p.copy(minMinutes = m) }, { Text(if (m == 0) "Any" else "$m min") }) }
                    }
                    Label("Published in the last")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AGES.forEach { d -> FilterChip(p.maxAgeDays == d, { p = p.copy(maxAgeDays = d) },
                            { Text(when (d) { 0 -> "Any time"; 1 -> "24 hours"; else -> "$d days" }) }) }
                    }
                    Label("Order")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistSort.entries.forEach { s -> FilterChip(p.sort == s.name, { p = p.copy(sort = s.name) }, { Text(s.label) }) }
                    }
                    Label(if (chosen.isEmpty()) "Shows: all (tick to limit)" else "Shows: ${chosen.size} selected")
                    Column(Modifier.heightIn(max = 4000.dp)) {
                        shows.forEach { s ->
                            Row(Modifier.fillMaxWidth().clickable {
                                val next = if (s.id in chosen) chosen - s.id else chosen + s.id
                                p = p.copy(podcastIds = next.joinToString(","))
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(s.id in chosen, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                                Text((if (s.autoDownload) "★ " else "") + s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Label(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
