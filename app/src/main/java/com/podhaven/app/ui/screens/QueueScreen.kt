package com.podhaven.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.db.EpisodeWithPodcast
import com.podhaven.app.data.db.SmartPlaylist
import com.podhaven.app.offline.OfflineReason
import com.podhaven.app.playback.SleepState
import com.podhaven.app.ui.Format
import com.podhaven.app.ui.components.EmptyState
import com.podhaven.app.ui.components.EpisodeRow
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.ScreenHeader
import com.podhaven.app.ui.components.SectionHeader
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun QueueScreen(onUnavailable: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dbQueue by remember { app.db.queue().observe() }.collectAsState(emptyList())
    val player by app.player.state.collectAsState()
    val nowPlaying by remember(player.episodeId) {
        player.episodeId?.let { app.db.episodes().observeWithPodcast(it) } ?: flowOf(null)
    }.collectAsState(null)
    var list by remember { mutableStateOf<List<EpisodeWithPodcast>>(emptyList()) }
    var dragging by remember { mutableStateOf(false) }
    var fitDialog by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<List<Long>?>(null) }
    var fitNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(dbQueue) { if (!dragging) list = dbQueue }

    val currentLeftMs = if (player.episodeId != null && player.durationMs > 0)
        ((player.durationMs - player.positionMs).coerceAtLeast(0) / player.speed.coerceAtLeast(0.5f)).toLong() else 0L
    val upNextMs = list.sumOf { app.repo.remainingMs(it) }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val f = list.indexOfFirst { it.episode.id == from.key }
        val t = list.indexOfFirst { it.episode.id == to.key }
        if (f >= 0 && t >= 0) {
            list = list.toMutableList().apply { add(t, removeAt(f)) }
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    ScreenHeader("Queue") {
        TextButton(onClick = { fitDialog = true }) {
            Icon(Icons.Rounded.Bedtime, null, Modifier.padding(end = 4.dp).size(18.dp)); Text("Fit to time")
        }
        if (list.isNotEmpty()) TextButton(onClick = {
            undo = list.map { it.episode.id }; fitNote = "Queue cleared"
            scope.launch { app.repo.clearQueue() }
        }) { Text("Clear") }
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            if (list.isEmpty() && nowPlaying == null) "Drag to reorder · swipe to remove"
            else "${Format.duration(currentLeftMs + upNextMs).ifBlank { "0 min" }} of listening · drag to reorder · swipe to remove",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp, 10.dp, 16.dp, 4.dp),
        )

        fitNote?.let { note ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    undo?.let { prev -> TextButton(onClick = {
                        scope.launch { app.repo.reorderQueue(prev) }; undo = null; fitNote = null
                    }) { Text("Undo") } }
                    TextButton(onClick = { fitNote = null; undo = null }) { Text("OK") }
                }
            }
        }

        if (list.isEmpty() && nowPlaying == null) {
            EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, "Your queue is empty",
                "Use ⋮ on any episode and choose Play next or Add to queue, or tap Fit to time to fill it from your favourites.")
            return@Column
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp + com.podhaven.app.ui.components.LocalBottomInset.current)) {
            nowPlaying?.let { np ->
                item(key = "np-header") {
                    SectionHeader("Now playing") {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp))
                    }
                }
                item(key = "np") { EpisodeRow(np, onUnavailable = onUnavailable) }
            }
            item(key = "un-header") {
                SectionHeader(if (list.isEmpty()) "Up next: nothing queued" else "Up next · ${Format.duration(upNextMs)}")
            }
            items(list, key = { it.episode.id }) { item ->
                ReorderableItem(reorderState, key = item.episode.id) { isDragging ->
                    // Removal waits for the in-row confirmation to close, so Undo is just "don't".
                    var confirm by remember { mutableStateOf<com.podhaven.app.ui.components.InlineConfirmation?>(null) }
                    val swipe = com.podhaven.app.ui.components.rememberFullSwipe {
                        val job = app.appScope.launch {
                            kotlinx.coroutines.delay(com.podhaven.app.ui.components.CONFIRM_MS); app.repo.removeFromQueue(item.episode.id)
                        }
                        confirm = com.podhaven.app.ui.components.InlineConfirmation("Removed from queue", Icons.Rounded.Delete) { job.cancel() }
                        false
                    }
                    SwipeToDismissBox(
                        state = swipe.state,
                        modifier = swipe.modifier,
                        backgroundContent = {
                            val toRight = swipe.state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer.copy(alpha = if (swipe.armed) 1f else 0.45f))
                                .padding(horizontal = 24.dp),
                                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                                    Text(if (swipe.armed) "Release to remove" else "Keep swiping to remove",
                                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        },
                    ) {
                        Surface(
                            color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background,
                            shadowElevation = if (isDragging) 8.dp else 0.dp,
                        ) {
                            Box {
                            EpisodeRow(item, onUnavailable = onUnavailable, trailing = {
                                IconButton(
                                    modifier = Modifier.draggableHandle(
                                        onDragStarted = {
                                            dragging = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragStopped = {
                                            dragging = false
                                            val ids = list.map { it.episode.id }
                                            scope.launch { app.repo.reorderQueue(ids) }
                                        },
                                    ),
                                    onClick = {},
                                ) { Icon(Icons.Rounded.DragHandle, "Reorder") }
                            })
                            com.podhaven.app.ui.components.InlineConfirm(confirm, Modifier.matchParentSize()) { confirm = null }
                            }
                        }
                    }
                }
            }
        }
    }

    if (fitDialog) {
        FitToTimeDialog(
            onDismiss = { fitDialog = false },
            onApply = { targetMs, fill, startTimer, playlist ->
                fitDialog = false
                scope.launch {
                    if (startTimer) app.sleepTimer.setMinutes((targetMs / 60_000L).toInt())
                    val r = app.repo.fitQueue(
                        budgetMs = targetMs - currentLeftMs, fill = fill, currentId = player.episodeId,
                        offline = app.connectivity.offlineReason.value != OfflineReason.NONE,
                        source = playlist?.let { app.playlists.matchesOnce(it) },
                    )
                    undo = r.previous
                    val parts = buildList {
                        if (r.removed > 0) add("removed ${r.removed}")
                        if (r.added > 0) add("added ${r.added}")
                        if (isEmpty()) add("queue already fits")
                    }
                    fitNote = parts.joinToString(", ").replaceFirstChar { it.uppercase() } +
                        " · ${Format.duration(currentLeftMs + r.totalMs).ifBlank { "0 min" }} queued"
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FitToTimeDialog(onDismiss: () -> Unit, onApply: (targetMs: Long, fill: Boolean, startTimer: Boolean, source: SmartPlaylist?) -> Unit) {
    val app = LocalApp.current
    val sleep by app.sleepTimer.state.collectAsState()
    val timerLeft = (sleep as? SleepState.At)?.let { (it.endsAtMs - System.currentTimeMillis()).coerceAtLeast(0) }
    // Use the running sleep timer, or a length picked on the hour / minute wheels.
    var useTimer by remember { mutableStateOf(timerLeft != null) }
    var hours by remember { mutableStateOf(2) }
    var mins by remember { mutableStateOf(0) }
    val minutes: Int? = if (useTimer) null else hours * 60 + mins
    var fill by remember { mutableStateOf(true) }
    var startTimer by remember { mutableStateOf(true) }
    val playlists by remember { app.db.playlists().observeAll() }.collectAsState(emptyList())
    var source by remember { mutableStateOf<SmartPlaylist?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fit queue to time") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How long do you want to listen?", style = MaterialTheme.typography.bodyMedium)
                if (timerLeft != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = useTimer, onClick = { useTimer = true },
                            label = { Text("Sleep timer (${Format.duration(timerLeft).ifBlank { "<1 min" }})") })
                        FilterChip(selected = !useTimer, onClick = { useTimer = false }, label = { Text("Choose a time") })
                    }
                }
                if (!useTimer) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        com.podhaven.app.ui.components.WheelPicker((0..8).toList(), hours, { hours = it }, { "$it" })
                        Text("h", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 8.dp))
                        com.podhaven.app.ui.components.WheelPicker((0..55 step 5).toList(), mins, { mins = it }, { "%02d".format(it) })
                        Text("min", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                FitOption("Trim to fit", "Drop episodes that would start after the time is up.", !fill) { fill = false }
                FitOption("Trim and fill", "Also top up from the list below.", fill) { fill = true }
                if (fill) {
                    Text("Fill from", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = source == null, onClick = { source = null }, label = { Text("★ Favourites") })
                        playlists.forEach { pl -> FilterChip(selected = source?.id == pl.id, onClick = { source = pl }, label = { Text(pl.name) }) }
                    }
                }
                if (minutes != null) {
                    Row(
                        Modifier.fillMaxWidth().selectable(startTimer, role = Role.Checkbox) { startTimer = !startTimer },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(startTimer, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
                        Text("Start a sleep timer for this long", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = minutes
                val target = if (m != null) m * 60_000L else timerLeft ?: 0L
                onApply(target, fill, m != null && startTimer, source)
            }, enabled = minutes != 0) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FitOption(title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(end = 8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
