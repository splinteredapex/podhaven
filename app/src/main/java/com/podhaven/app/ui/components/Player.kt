package com.podhaven.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.db.EpisodeWithPodcast
import com.podhaven.app.playback.SleepState
import com.podhaven.app.ui.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
private fun currentEpisode(): EpisodeWithPodcast? {
    val app = LocalApp.current
    val ui by app.player.state.collectAsState()
    val id = ui.episodeId
    val flow = remember(id) { if (id == null) flowOf(null) else app.db.episodes().observeWithPodcast(id) }
    return flow.collectAsState(null).value
}

@Composable
fun MiniPlayer(onExpand: () -> Unit) {
    val app = LocalApp.current
    val ui by app.player.state.collectAsState()
    val ep = currentEpisode() ?: return

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand),
    ) {
        Column {
            LinearProgressIndicator(
                progress = { if (ui.durationMs > 0) ui.positionMs.toFloat() / ui.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
            )
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(ep.art, 44.dp, corner = 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ep.episode.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ep.podcastTitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { app.player.skipBack() }) { Icon(Icons.Rounded.Replay10, "Skip back") }
                Box(contentAlignment = Alignment.Center) {
                    FilledIconButton(onClick = { app.player.togglePlay() }, modifier = Modifier.size(44.dp)) {
                        Icon(if (ui.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.playWhenReady) "Pause" else "Play")
                    }
                    if (ui.playWhenReady && ui.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.size(50.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

private val SPEEDS = listOf(0.8f, 1.0f, 1.1f, 1.2f, 1.3f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90, 120, 180)

@Composable
fun FullPlayer(onClose: () -> Unit, embedded: Boolean = false) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val ui by app.player.state.collectAsState()
    val settings by app.settingsState.collectAsState()
    val sleep by app.sleepTimer.state.collectAsState()
    val queue by remember { app.db.queue().observe() }.collectAsState(emptyList())
    val ep = currentEpisode()

    if (!embedded) BackHandler(onBack = onClose)

    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    var chapterSheet by remember { mutableStateOf(false) }
    val chapters by androidx.compose.runtime.produceState(emptyList<com.podhaven.app.playback.Chapter>(), ep?.episode?.id) {
        value = ep?.episode?.let { com.podhaven.app.playback.Chapters.forEpisode(it, online = !app.connectivity.isOffline) } ?: emptyList()
    }
    val currentChapter = chapters.lastOrNull { it.startMs <= ui.positionMs }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), MaterialTheme.colorScheme.background),
                    ),
                )
                .then(if (embedded) Modifier else Modifier.statusBarsPadding().navigationBarsPadding())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (embedded) Spacer(Modifier.width(48.dp))
                else IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player", Modifier.size(32.dp)) }
                Text("Now playing", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }

            Spacer(Modifier.height(12.dp))
            Artwork(ep?.art, 280.dp, corner = 22.dp)
            Spacer(Modifier.height(24.dp))

            Text(ep?.episode?.title ?: "", style = MaterialTheme.typography.titleLarge, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(ep?.podcastTitle ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            if (chapters.isNotEmpty()) {
                androidx.compose.material3.AssistChip(
                    onClick = { chapterSheet = true },
                    label = { Text(currentChapter?.title ?: "Chapters", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.List, null, Modifier.size(18.dp)) },
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(Modifier.height(16.dp))
            val dur = ui.durationMs.coerceAtLeast(1)
            Slider(
                value = if (dragging) dragValue else (ui.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = { app.player.seekTo((dragValue * dur).toLong()); dragging = false },
            )
            Row(Modifier.fillMaxWidth()) {
                val shownPos = if (dragging) (dragValue * dur).toLong() else ui.positionMs
                Text(Format.clock(shownPos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("-" + Format.clock(ui.durationMs - shownPos), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                SkipButton(back = true, seconds = settings.skipBackSec) { app.player.skipBack() }
                Box(contentAlignment = Alignment.Center) {
                FilledIconButton(
                    onClick = { app.player.togglePlay() },
                    modifier = Modifier.size(84.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(if (ui.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (ui.playWhenReady) "Pause" else "Play", Modifier.size(48.dp))
                }
                if (ui.playWhenReady && ui.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.size(94.dp), strokeWidth = 3.dp)
                }
                SkipButton(back = false, seconds = settings.skipForwardSec) { app.player.skipForward() }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Box {
                    FilterChip(selected = ui.speed != 1f, onClick = { speedMenu = true },
                        label = { Text(Format.speed(ui.speed)) }, leadingIcon = { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)) })
                    DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                        SPEEDS.forEach { s ->
                            DropdownMenuItem(text = { Text(Format.speed(s)) }, onClick = { speedMenu = false; app.player.setSpeed(s) })
                        }
                    }
                }
                Box {
                    val sleepLabel = sleepLabel(sleep)
                    FilterChip(selected = sleep != SleepState.Off, onClick = { sleepMenu = true },
                        label = { Text(sleepLabel) }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(18.dp)) })
                    DropdownMenu(sleepMenu, onDismissRequest = { sleepMenu = false }) {
                        SLEEP_MINUTES.forEach { m ->
                            DropdownMenuItem(text = { Text(if (m >= 120) "${m / 60} hours" else "$m minutes") }, onClick = { sleepMenu = false; app.sleepTimer.setMinutes(m) })
                        }
                        DropdownMenuItem(text = { Text("End of episode") }, onClick = { sleepMenu = false; app.sleepTimer.endOfEpisode() })
                        if (sleep != SleepState.Off) {
                            DropdownMenuItem(text = { Text("Turn off") }, onClick = { sleepMenu = false; app.sleepTimer.cancel() })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(selected = settings.skipSilence,
                    onClick = { scope.launch { app.settings.update { it.copy(skipSilence = !it.skipSilence) } } },
                    label = { Text("Skip silence") }, leadingIcon = { Icon(Icons.Rounded.ContentCut, null, Modifier.size(18.dp)) })
                val night by app.night.active.collectAsState()
                FilterChip(selected = night, onClick = { app.night.toggle() },
                    label = { Text("Night") }, leadingIcon = { Icon(Icons.Rounded.DarkMode, null, Modifier.size(18.dp)) })
                FilterChip(selected = settings.volumeBoost,
                    onClick = { scope.launch { app.settings.update { it.copy(volumeBoost = !it.volumeBoost) } } },
                    label = { Text("Boost") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(18.dp)) })
            }
            VolumeRow()

            Spacer(Modifier.weight(1f))
            val next = queue.firstOrNull()
            if (next != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(next.art, 40.dp, corner = 6.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Up next", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(next.episode.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { app.player.next() }) { Icon(Icons.Rounded.SkipNext, "Play next now") }
                    }
                }
            }
        }
    }
    if (chapterSheet) ChaptersDialog(chapters, currentChapter,
        onPick = { ms -> chapterSheet = false; ep?.episode?.id?.let { app.player.playAt(it, ms) } },
        onDismiss = { chapterSheet = false })
}

@Composable
private fun ChaptersDialog(chapters: List<com.podhaven.app.playback.Chapter>, current: com.podhaven.app.playback.Chapter?,
                           onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chapters") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn {
                items(chapters.size) { i ->
                    val c = chapters[i]
                    Row(Modifier.fillMaxWidth().clickable { onPick(c.startMs) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.clock(c.startMs), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(64.dp))
                        Text(c.title, style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (c == current) androidx.compose.ui.text.font.FontWeight.Bold else null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SkipButton(back: Boolean, seconds: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(64.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(if (back) Icons.Rounded.Replay10 else Icons.Rounded.Forward30, null, Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (seconds == (if (back) 10 else 30)) 1f else 0f))
            if (seconds != (if (back) 10 else 30)) {
                Text((if (back) "−" else "+") + seconds, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun sleepLabel(state: SleepState): String {
    val now by produceState(System.currentTimeMillis(), state) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    return when (state) {
        SleepState.Off -> "Sleep"
        SleepState.EndOfEpisode -> "End of ep"
        is SleepState.At -> {
            val left = ((state.endsAtMs - now) / 1000).coerceAtLeast(0)
            if (left >= 3600) "%d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60)
            else "%d:%02d".format(left / 60, left % 60)
        }
    }
}

/** Fine in-app volume: 1 % steps on a log curve, on top of the phone's volume. Great for quiet listening in bed. */
@Composable
private fun VolumeRow() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val pct by app.volumePct.collectAsState()
    fun set(v: Int, save: Boolean) {
        app.volumePct.value = v.coerceIn(1, 100)
        if (save) scope.launch { app.settings.update { it.copy(playerVolume = app.volumePct.value) } }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (pct < 34) Icons.AutoMirrored.Rounded.VolumeMute else if (pct < 67) Icons.AutoMirrored.Rounded.VolumeDown else Icons.AutoMirrored.Rounded.VolumeUp,
            "Volume", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp).size(22.dp),
        )
        IconButton(onClick = { set(pct - 1, true) }) {
            Icon(androidx.compose.material.icons.Icons.Rounded.Remove, "Quieter")
        }
        Slider(
            value = pct.toFloat(), onValueChange = { set(it.toInt(), false) },
            onValueChangeFinished = { set(pct, true) },
            valueRange = 1f..100f, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { set(pct + 1, true) }) {
            Icon(androidx.compose.material.icons.Icons.Rounded.Add, "Louder")
        }
        Text("$pct%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(40.dp))
    }
}
