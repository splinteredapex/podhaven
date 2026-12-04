package com.podhaven.app.ui.screens

import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.podhaven.app.data.prefs.AppSettings
import com.podhaven.app.data.prefs.ThemeMode
import com.podhaven.app.ui.components.LocalApp
import com.podhaven.app.ui.components.ScreenHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(showMessage: (String) -> Unit, onManageShows: () -> Unit, onStats: () -> Unit) {
    val app = LocalApp.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settingsState.collectAsState()
    fun set(block: (AppSettings) -> AppSettings) { scope.launch { app.settings.update(block) } }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        showMessage("Importing subscriptions…")
        app.appScope.launch {
            val result = runCatching {
                app.contentResolver.openInputStream(uri)!!.use { app.repo.importOpml(it) }
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { (ok, bad) -> showMessage("Imported $ok shows" + if (bad > 0) ", $bad failed" else "") }
                    .onFailure { showMessage("That file isn't a valid OPML export") }
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val xml = app.repo.exportOpml()
                withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri)!!.use { it.write(xml.toByteArray()) } }
            }.onSuccess { showMessage("Subscriptions exported") }.onFailure { showMessage("Export failed") }
        }
    }

    ScreenHeader("Settings")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {

        Group("Appearance")
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(ThemeMode.DARK to "Carbon", ThemeMode.LIGHT to "Light", ThemeMode.SYSTEM to "System")
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(
                        selected = s.theme == m, onClick = { set { it.copy(theme = m) } },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(label) }
                }
            }
        }

        Text("Accent colour", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 8.dp, 16.dp, 4.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            com.podhaven.app.ui.theme.Accent.entries.forEach { a ->
                val sel = s.accent == a.name
                androidx.compose.foundation.layout.Box(
                    Modifier.size(36.dp)
                        .then(if (sel) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape) else Modifier)
                        .padding(4.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(a.color)
                        .clickable(onClickLabel = a.label) { set { it.copy(accent = a.name) } },
                    contentAlignment = Alignment.Center,
                ) { if (sel) Icon(androidx.compose.material.icons.Icons.Rounded.Check, a.label, tint = Color.Black, modifier = Modifier.size(18.dp)) }
            }
        }

        Group("Offline")
        Toggle("Force offline mode", "Offline turns on by itself in aeroplane mode or with no connection",
            s.forceOffline) { v -> set { it.copy(forceOffline = v) } }

        Group("Downloads")
        Toggle("Auto-downloads on Wi-Fi only", "Episodes you download by hand always start straight away",
            s.wifiOnlyDownloads) { v -> set { it.copy(wifiOnlyDownloads = v) } }
        Toggle("Delete played episodes", "Frees space once you finish an episode",
            s.autoDeletePlayed) { v -> set { it.copy(autoDeletePlayed = v) } }
        Choice("Keep per show", "Latest downloads kept for each show (queued episodes are always kept)",
            s.keepLatestPerShow, listOf(1, 2, 3, 5, 10, 25, 0), { if (it == 0) "Unlimited" else "$it episodes" }) { v ->
            set { it.copy(keepLatestPerShow = v) }
        }
        Choice("Storage limit", "Oldest played downloads are removed first",
            s.storageCapMb, listOf(1024, 2048, 4096, 8192, 16384, 0), { if (it == 0) "No limit" else "${it / 1024} GB" }) { v ->
            set { it.copy(storageCapMb = v) }
        }
        Choice("Check for new episodes", null, s.refreshHours, listOf(1, 2, 4, 8, 12, 24), { "Every $it h" }) { v ->
            set { it.copy(refreshHours = v) }
        }

        Group("Playback")
        Choice("Skip back", null, s.skipBackSec, listOf(5, 10, 15, 30), { "$it seconds" }) { v -> set { it.copy(skipBackSec = v) } }
        Choice("Skip forward", null, s.skipForwardSec, listOf(10, 15, 30, 45, 60), { "$it seconds" }) { v -> set { it.copy(skipForwardSec = v) } }
        Toggle("Skip silence", "Trims quiet gaps to save time", s.skipSilence) { v -> set { it.copy(skipSilence = v) } }
        Toggle("Volume boost", "Makes quiet shows louder", s.volumeBoost) { v -> set { it.copy(volumeBoost = v) } }
        Toggle("Continue with queue", "Play the next queued episode automatically", s.autoPlayQueue) { v ->
            set { it.copy(autoPlayQueue = v) }
        }
        Text("Skip interval changes apply the next time playback starts.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))

        Group("Subscriptions")
        Action("Manage shows", "Review subscriptions and favourites, unsubscribe") { onManageShows() }
        Action("Listening stats", "Hours per show, total listened, time saved") { onStats() }
        Action("Import OPML", "Bring shows over from another app") { importer.launch(arrayOf("*/*")) }
        Action("Export OPML", "Back up your subscriptions") { exporter.launch("podhaven-subscriptions.opml") }

        Group("Updates")
        var checking by remember { mutableStateOf(false) }
        Action("Check for updates", if (checking) "Checking…" else "Installed: ${com.podhaven.app.BuildConfig.VERSION_NAME}") {
            if (!checking) { checking = true; scope.launch {
                val u = com.podhaven.app.util.Updater.check(); checking = false
                app.availableUpdate.value = u
                if (u == null) showMessage("You're on the latest version") else app.showUpdatePrompt.value = true
            } }
        }

        Group("Help")
        Action("Export log", "Share the app log (errors, downloads, playback) so problems can be diagnosed") {
            runCatching {
                val f = com.podhaven.app.util.AppLog.exportFile(app, com.podhaven.app.BuildConfig.VERSION_NAME)
                val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", f)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Podhaven log")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(android.content.Intent.createChooser(send, "Send Podhaven log").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { showMessage("Couldn't export the log") }
        }

        Group("About")
        Action("Podhaven ${com.podhaven.app.BuildConfig.VERSION_NAME}", "Search powered by Apple Podcasts. Any RSS feed works too.") {}
    }
}

@Composable
private fun Group(title: String) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp))
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Choice(title: String, subtitle: String?, value: T, options: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(label(value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

@Composable
private fun Action(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
