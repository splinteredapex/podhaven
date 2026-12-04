package com.podhaven.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.net.PODCAST_GENRES
import com.podhaven.app.data.net.SearchResult
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import com.podhaven.app.offline.OfflineReason
import com.podhaven.app.ui.components.Artwork
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.SectionHeader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(onOpenPodcast: (Long) -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val offline by app.connectivity.offlineReason.collectAsState()
    val subscribed by app.db.podcasts().observeFeedUrls().collectAsState(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var top by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var genre by rememberSaveable { mutableStateOf<Int?>(null) }
    var topLoading by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(DiscoverSort.TOP) }
    var sortMenu by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rssDialog by remember { mutableStateOf(false) }
    val adding = remember { mutableStateListOf<String>() }

    val online = offline == OfflineReason.NONE

    LaunchedEffect(online, genre) {
        if (!online) return@LaunchedEffect
        topLoading = true
        top = runCatching { app.directory.top(genre) }.getOrDefault(emptyList())
        topLoading = false
    }
    // Debounced search as you type.
    LaunchedEffect(query, online) {
        if (!online || query.isBlank()) { results = emptyList(); error = null; return@LaunchedEffect }
        delay(400)
        loading = true
        runCatching { app.directory.search(query) }
            .onSuccess { results = it; error = null }
            .onFailure { error = "Search failed. Check your connection." }
        loading = false
    }

    fun subscribe(r: SearchResult) {
        adding += r.feedUrl
        scope.launch {
            runCatching { app.repo.subscribe(r.feedUrl, r.artworkUrl) }
                .onSuccess { showMessage("Subscribed to ${r.title}") }
                .onFailure { showMessage("Couldn't load that feed") }
            adding -= r.feedUrl
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("Discover", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp))
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Search...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Clear, "Clear") } },
                singleLine = true, enabled = online,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = { rssDialog = true }, enabled = online, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Link, "Add by RSS link")
            }
            Spacer(Modifier.width(4.dp))
            Box {
                FilledTonalIconButton(onClick = { sortMenu = true }, enabled = online, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SwapVert, "Sort")
                }
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                    DiscoverSort.entries.forEach { o ->
                        DropdownMenuItem(
                            text = { Column { Text(o.label); Text(o.hint, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                            leadingIcon = { if (sort == o) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = { sort = o; sortMenu = false },
                        )
                    }
                }
            }
        }

        if (!online) {
            EmptyState(Icons.Rounded.CloudOff, "You're offline", "Search needs a connection. Your downloads are still in Library.")
            return@Column
        }

        Box(Modifier.fillMaxSize()) {
            val list = if (query.isBlank()) sort.apply(top) else results
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                if (query.isBlank()) {
                    item(key = "genres") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PODCAST_GENRES, key = { it.first }) { (label, id) ->
                                FilterChip(selected = genre == id, onClick = { genre = id }, label = { Text(label) })
                            }
                        }
                    }
                    item(key = "hint") {
                        Text(
                            "Tap + to follow a show, or tap it to browse episodes first.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    item(key = "top-header") {
                        val name = PODCAST_GENRES.firstOrNull { it.second == genre }?.first ?: "Top"
                        SectionHeader(if (genre == null) sort.label else "${sort.label} · $name")
                    }
                    if (topLoading && top.isEmpty()) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
                }
                error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }
                itemsIndexed(list, key = { _, r -> r.feedUrl }) { index, r ->
                    val isSub = r.feedUrl in subscribed
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    runCatching { app.db.podcasts().byFeed(r.feedUrl)?.id ?: app.repo.subscribe(r.feedUrl, r.artworkUrl) }
                                        .onSuccess(onOpenPodcast)
                                        .onFailure { showMessage("Couldn't load that feed") }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (query.isBlank() && sort == DiscoverSort.TOP) {
                            Text("${index + 1}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Artwork(r.artworkUrl, 60.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(r.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(r.genre, if (r.episodeCount > 0) "${r.episodeCount} episodes" else null).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            r.feedUrl in adding -> CircularProgressIndicator(Modifier.size(24.dp).padding(2.dp), strokeWidth = 2.dp)
                            isSub -> Icon(Icons.Rounded.Check, "Subscribed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
                            else -> IconButton(onClick = { subscribe(r) }) { Icon(Icons.Rounded.Add, "Subscribe") }
                        }
                    }
                }
            }
            if (loading || (topLoading && top.isNotEmpty() && query.isBlank())) CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(24.dp))
        }
    }

    if (rssDialog) {
        var url by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) rssDialog = false },
            title = { Text("Add by RSS link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, singleLine = true,
                        placeholder = { Text("https://example.com/feed.xml") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Text(
                        "Patreon premium episodes: on a creator you support, look for \"Listen on other podcast apps\" " +
                            "(or \"Audio RSS link\"), copy the link and paste it here. Keep it private: it contains your login key.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = url.isNotBlank() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        runCatching { app.repo.subscribe(url) }
                            .onSuccess { rssDialog = false; onOpenPodcast(it) }
                            .onFailure { showMessage("That link isn't a podcast feed") }
                        busy = false
                    }
                }) { Text(if (busy) "Adding…" else "Add") }
            },
            dismissButton = { TextButton(onClick = { rssDialog = false }) { Text("Cancel") } },
        )
    }
}

/** Sorts Apple actually supports: chart rank is Apple's popularity/trending signal; the rest re-order the chart. */
enum class DiscoverSort(val label: String, val hint: String) {
    TOP("Top chart", "Apple's ranking: popular and trending now"),
    RECENT("Recently updated", "Shows with the newest episodes first"),
    EPISODES("Most episodes", "Biggest back catalogue first"),
    AZ("A to Z", "Alphabetical");

    fun apply(list: List<SearchResult>): List<SearchResult> = when (this) {
        TOP -> list
        RECENT -> list.sortedByDescending { it.latestRelease }
        EPISODES -> list.sortedByDescending { it.episodeCount }
        AZ -> list.sortedBy { it.title.lowercase().removePrefix("the ") }
    }
}
