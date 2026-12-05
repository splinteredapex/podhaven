package com.podhaven.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.db.DownloadState
import com.podhaven.app.data.db.EpisodeWithPodcast
import com.podhaven.app.offline.OfflineReason
import com.podhaven.app.ui.Format
import kotlinx.coroutines.launch

/** Shared episode row: tap to play, download button, overflow for queue + played actions. */
@Composable
fun EpisodeRow(
    item: EpisodeWithPodcast,
    showPodcast: Boolean = true,
    onUnavailable: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
    /** Swipe right = add to queue, swipe left = toggle played. Off inside the queue (it has its own swipe). */
    swipe: Boolean = trailing == null,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val offline by app.connectivity.offlineReason.collectAsState()
    val nowPlaying by app.nowPlayingId.collectAsState()
    val ep = item.episode
    val available = offline == OfflineReason.NONE || ep.isDownloaded
    var menu by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(false) }

    val rowContent: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { if (available) app.player.play(ep.id) else onUnavailable() }
                .alpha(if (available) 1f else 0.45f)
                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Artwork(item.art, 56.dp)
                if (nowPlaying == ep.id) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center).size(28.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (showPodcast) {
                    Text(item.podcastTitle, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (ep.played) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ep.played) {
                        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        listOf(Format.date(ep.pubDate), if (ep.played) "Played" else Format.remaining(ep.positionMs, ep.durationMs))
                            .filter { it.isNotBlank() }.joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ep.downloadError != null && (ep.downloadState == DownloadState.QUEUED || ep.downloadState == DownloadState.DOWNLOADING)) {
                    Text("Retrying: ${ep.downloadError}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!ep.played && ep.positionMs > 0 && ep.durationMs > 0) {
                    LinearProgressIndicator(
                        progress = { (ep.positionMs.toFloat() / ep.durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(0.6f).height(3.dp).padding(top = 2.dp),
                        drawStopIndicator = {},
                    )
                }
            }
            if (trailing != null) trailing() else DownloadButton(item)
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Play next") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) },
                        onClick = { menu = false; scope.launch { app.repo.playNext(ep.id) } })
                    DropdownMenuItem(text = { Text("Add to queue") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                        onClick = { menu = false; scope.launch { app.repo.addToQueue(ep.id) } })
                    DropdownMenuItem(
                        text = { Text(if (ep.played) "Mark as unplayed" else "Mark as played") },
                        leadingIcon = { Icon(if (ep.played) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle, null) },
                        onClick = { menu = false; scope.launch { app.repo.setPlayed(ep.id, !ep.played) } })
                    if (ep.isDownloaded) {
                        DropdownMenuItem(text = { Text("Delete download") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menu = false; scope.launch { app.downloads.delete(ep.id) } })
                    }
                    DropdownMenuItem(text = { Text("Show notes") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Notes, null) },
                        onClick = { menu = false; notes = true })
                }
            }
        }
    }
    if (!swipe) rowContent() else {
        // Confirmation shows in the row itself, with Undo. "Played" is only saved once the confirmation
        // closes, so the row doesn't vanish from unplayed lists before you can undo.
        var confirm by remember { mutableStateOf<InlineConfirmation?>(null) }
        val swipe = rememberFullSwipe { v ->
            when (v) {
                androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> {
                    app.appScope.launch { app.repo.addToQueue(ep.id) }
                    confirm = InlineConfirmation("Added to queue", Icons.AutoMirrored.Rounded.PlaylistAdd) {
                        app.appScope.launch { app.repo.removeFromQueue(ep.id) }
                    }
                }
                androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> {
                    val toPlayed = !ep.played
                    val job = app.appScope.launch { kotlinx.coroutines.delay(CONFIRM_MS); app.repo.setPlayed(ep.id, toPlayed) }
                    confirm = InlineConfirmation(if (toPlayed) "Marked played" else "Marked unplayed", Icons.Rounded.CheckCircle) { job.cancel() }
                }
                else -> {}
            }
            false   // snap back: the row stays put
        }
        val swipeState = swipe.state
        androidx.compose.material3.SwipeToDismissBox(
            state = swipeState,
            modifier = swipe.modifier,
            backgroundContent = {
                val toRight = swipeState.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            (if (toRight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer)
                                .copy(alpha = if (swipe.armed) 1f else 0.45f),
                        )
                        .padding(horizontal = 24.dp),
                    contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (toRight) Icons.AutoMirrored.Rounded.PlaylistAdd else Icons.Rounded.CheckCircle, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (swipe.armed) "Release to " else "Keep swiping to ") +
                                (if (toRight) "queue" else if (ep.played) "mark unplayed" else "mark played"),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            },
        ) {
            Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                rowContent()
                InlineConfirm(confirm, Modifier.matchParentSize()) { confirm = null }
            }
        }
    }

    if (notes) {
        val text by androidx.compose.runtime.produceState<String?>(null, ep.id) {
            value = ep.description.ifBlank { app.db.episodes().description(ep.id).orEmpty() }
        }
        AlertDialog(
            onDismissRequest = { notes = false },
            title = { Text(ep.title) },
            text = {
                val t = text
                if (t == null) CircularProgressIndicator(Modifier.size(28.dp))
                else ShowNotesText(Format.plain(t).ifBlank { "No show notes." },
                    onSeek = { ms -> notes = false; app.player.playAt(ep.id, ms) })
            },
            confirmButton = { TextButton(onClick = { notes = false }) { Text("Close") } },
        )
    }
}

@Composable
fun DownloadButton(item: EpisodeWithPodcast) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val ep = item.episode
    when (ep.downloadState) {
        DownloadState.DONE -> IconButton(onClick = {}) {
            Icon(Icons.Rounded.DownloadDone, "Downloaded", tint = MaterialTheme.colorScheme.primary)
        }
        DownloadState.QUEUED, DownloadState.DOWNLOADING -> IconButton(onClick = { scope.launch { app.downloads.cancel(ep.id) } }) {
            Box(contentAlignment = Alignment.Center) {
                if (ep.downloadState == DownloadState.QUEUED || ep.downloadProgress == 0) {
                    CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
                } else {
                    CircularProgressIndicator(progress = { ep.downloadProgress / 100f }, modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                }
                Icon(Icons.Rounded.Close, "Cancel download", Modifier.size(14.dp))
            }
        }
        DownloadState.FAILED -> {
            var why by remember { mutableStateOf(false) }
            IconButton(onClick = { why = true }) {
                Icon(Icons.Rounded.ErrorOutline, "Download failed: see why", tint = MaterialTheme.colorScheme.error)
            }
            if (why) androidx.compose.material3.AlertDialog(
                onDismissRequest = { why = false },
                title = { Text("Download failed") },
                text = { Text((ep.downloadError ?: "No reason was recorded.") + "\n\nDetails are in Settings > Export log.") },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { why = false; scope.launch { app.downloads.enqueue(ep.id) } }) { Text("Retry") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { why = false }) { Text("Close") } },
            )
        }
        else -> IconButton(
            onClick = { scope.launch { app.downloads.enqueue(ep.id) } },
            enabled = app.connectivity.offlineReason.collectAsState().value == OfflineReason.NONE,
        ) { Icon(Icons.Rounded.Download, "Download") }
    }
}

/** A swipe state that only acts on a deliberate drag past just over half the row, never on a quick flick. */
class FullSwipe(val state: androidx.compose.material3.SwipeToDismissBoxState, val modifier: Modifier) {
    /** True once the finger is far enough that letting go will trigger the action. */
    val armed: Boolean get() = state.targetValue != androidx.compose.material3.SwipeToDismissBoxValue.Settled
}

const val FULL_SWIPE = 0.55f

/** [onSwipe] runs only for a deliberate, near-full swipe; return true to let the row slide away, false to snap back. */
@Composable
fun rememberFullSwipe(onSwipe: (androidx.compose.material3.SwipeToDismissBoxValue) -> Boolean): FullSwipe {
    var width by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val holder = remember { arrayOfNulls<androidx.compose.material3.SwipeToDismissBoxState>(1) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == androidx.compose.material3.SwipeToDismissBoxValue.Settled) true else {
                // Flings are ignored: the row must actually be dragged most of the way across.
                val off = runCatching { kotlin.math.abs(holder[0]!!.requireOffset()) }.getOrDefault(0f)
                if (width > 0 && off >= width * FULL_SWIPE) onSwipe(v) else false
            }
        },
        positionalThreshold = { total -> total * FULL_SWIPE },
    )
    holder[0] = state
    // A small buzz the moment the swipe is far enough to count.
    val armed = state.targetValue != androidx.compose.material3.SwipeToDismissBoxValue.Settled
    androidx.compose.runtime.LaunchedEffect(armed) {
        if (armed) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
    }
    return FullSwipe(state, Modifier.onSizeChanged { width = it.width })
}

const val CONFIRM_MS = 3_000L

/** What a row says after a swipe, and how to undo it. */
class InlineConfirmation(val text: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val undo: () -> Unit)

/** Covers the row for a few seconds after a swipe: what happened, plus Undo. */
@Composable
fun InlineConfirm(c: InlineConfirmation?, modifier: Modifier, onDone: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(c) { if (c != null) { kotlinx.coroutines.delay(CONFIRM_MS); onDone() } }
    androidx.compose.animation.AnimatedVisibility(c != null, modifier = modifier,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        val shown = remember { mutableStateOf(c) }.also { if (c != null) it.value = c }.value ?: return@AnimatedVisibility
        Row(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(shown.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(shown.text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { shown.undo(); onDone() }) { Text("Undo") }
        }
    }
}
