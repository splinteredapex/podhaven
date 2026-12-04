package com.podhaven.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.podhaven.app.util.UpdateInfo
import com.podhaven.app.util.Updater
import kotlinx.coroutines.launch

@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        title = { Text("Update to ${info.versionName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (info.notes.isNotBlank()) {
                    Text("What's new", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(info.notes, style = MaterialTheme.typography.bodyMedium)
                }
                progress?.let { LinearProgressIndicator(progress = { it / 100f }); Text("Downloading… $it%") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text("Your shows, downloads and progress are kept.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = progress == null, onClick = {
                progress = 0; error = null
                scope.launch {
                    runCatching { Updater.download(app, info) { progress = it } }
                        .onSuccess { Updater.install(app, it); onDismiss() }
                        .onFailure { error = "Download failed: ${it.message}"; progress = null }
                }
            }) { Text("Update") }
        },
        dismissButton = { TextButton(enabled = progress == null, onClick = onDismiss) { Text("Later") } },
    )
}
