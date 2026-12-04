package com.podhaven.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.db.Podcast
import com.podhaven.app.data.net.Patreon
import com.podhaven.app.ui.components.Artwork
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.PatreonTag
import kotlinx.coroutines.launch

/** All subscriptions in one place: favourite (★ = auto-download) toggle, unsubscribe, open. */
@Composable
fun ManageShowsScreen(onOpenPodcast: (Long) -> Unit, onBack: () -> Unit, showMessage: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val shows by app.db.podcasts().observeAll().collectAsState(emptyList())
    var favouritesOnly by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Podcast?>(null) }
    val favCount = shows.count { it.autoDownload }
    val list = if (favouritesOnly) shows.filter { it.autoDownload } else shows

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Your shows", style = MaterialTheme.typography.headlineSmall)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !favouritesOnly, onClick = { favouritesOnly = false }, label = { Text("All (${shows.size})") })
            FilterChip(selected = favouritesOnly, onClick = { favouritesOnly = true }, label = { Text("★ Favourites ($favCount)") })
        }
        Text(
            "★ Favourites auto-download new episodes and are used to fill your queue.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp, 8.dp),
        )

        if (list.isEmpty()) {
            EmptyState(Icons.Rounded.Podcasts,
                if (favouritesOnly) "No favourites yet" else "No shows yet",
                if (favouritesOnly) "Tap the ☆ next to a show to make it a favourite." else "Find shows in Discover.")
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenPodcast(p.id) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(p.artworkUrl, 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(p.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (Patreon.isPatreon(p.feedUrl)) PatreonTag()
                    }
                    IconButton(onClick = { scope.launch { app.repo.setAutoDownload(p.id, !p.autoDownload) } }) {
                        if (p.autoDownload) Icon(Icons.Rounded.Star, "Remove from favourites", tint = MaterialTheme.colorScheme.secondary)
                        else Icon(Icons.Rounded.StarBorder, "Add to favourites")
                    }
                    IconButton(onClick = { confirm = p }) { Icon(Icons.Rounded.Delete, "Unsubscribe") }
                }
            }
        }
    }

    confirm?.let { p ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Unsubscribe from ${p.title}?") },
            text = { Text("Its downloaded episodes will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch {
                        app.db.episodes().downloadedFor(p.id).forEach { app.downloads.delete(it.id) }
                        app.repo.setSubscribed(p.id, false)
                        showMessage("Unsubscribed from ${p.title}")
                    }
                }) { Text("Unsubscribe") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
