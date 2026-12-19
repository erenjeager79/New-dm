package dev.flux.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flux.app.ui.theme.FluxColors
import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.DownloadTask

@Composable
fun DownloadsScreen(
    modifier: Modifier = Modifier,
    tasks: List<DownloadTask>,
    statusBanner: String?,
    onEnqueue: (String) -> Unit,
    onEnqueueBatch: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String, Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onShare: (String, String?) -> Unit,
    onDismissBanner: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var urlText by remember { mutableStateOf("") }
    var showBatchDialog by remember { mutableStateOf(false) }
    var batchText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<DownloadTask?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Flux Engine",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = FluxColors.TextPrimary
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Direct HTTP/HTTPS URL") },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                    if (pasted.isNotEmpty()) {
                        urlText = pasted
                        onEnqueue(pasted)
                    } else if (urlText.isNotBlank()) {
                        onEnqueue(urlText)
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = FluxColors.Primary)
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null)
                Text("  Paste & Download")
            }
            OutlinedButton(onClick = { showBatchDialog = true }) {
                Text("Batch")
            }
        }

        if (statusBanner != null) {
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = FluxColors.CardElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusBanner,
                        modifier = Modifier.weight(1f),
                        color = FluxColors.Warning,
                        style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = onDismissBanner) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = FluxColors.TextSecondary)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (tasks.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = FluxColors.Card)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("No downloads yet", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Paste a direct HTTP/HTTPS URL or share a link into Flux Engine to begin.",
                        color = FluxColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(tasks, key = { it.id }) { task ->
                    DownloadItemCard(
                        task = task,
                        onPause = { onPause(task.id) },
                        onResume = { onResume(task.id) },
                        onRetry = { onRetry(task.id) },
                        onCancel = { onCancel(task.id) },
                        onDeleteRequest = { pendingDelete = task },
                        onOpen = { task.destinationUri?.let(onOpen) },
                        onShare = { task.destinationUri?.let { onShare(it, task.mimeType) } }
                    )
                }
            }
        }
    }

    if (showBatchDialog) {
        AlertDialog(
            onDismissRequest = { showBatchDialog = false },
            containerColor = FluxColors.Card,
            title = { Text("Batch URL Input", color = FluxColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = batchText,
                    onValueChange = { batchText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    label = { Text("One HTTP/HTTPS URL per line") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onEnqueueBatch(batchText)
                    batchText = ""
                    showBatchDialog = false
                }) { Text("Queue All") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = FluxColors.Card,
            title = { Text("Delete download record?", color = FluxColors.TextPrimary) },
            text = {
                Text(
                    "Remove \"${task.fileName}\" from Flux Engine? Partial temporary data will be deleted.",
                    color = FluxColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = FluxColors.Danger),
                    onClick = {
                        onRemove(task.id, true)
                        pendingDelete = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DownloadItemCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDeleteRequest: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = FluxColors.Card)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.fileName,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = FluxColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = task.state.name,
                    color = when (task.state) {
                        DownloadState.COMPLETED -> FluxColors.LiveSpeed
                        DownloadState.FAILED -> FluxColors.Danger
                        DownloadState.DOWNLOADING -> FluxColors.Primary
                        else -> FluxColors.TextSecondary
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(Modifier.height(8.dp))
            val fraction = task.progressFraction
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (task.state == DownloadState.COMPLETED) FluxColors.LiveSpeed else FluxColors.Primary,
                    trackColor = FluxColors.Border
                )
            } else if (task.state.isActive) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = FluxColors.Primary,
                    trackColor = FluxColors.Border
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val sizeLabel = "${formatBytes(task.writtenBytes)} / ${task.totalBytes?.let(::formatBytes) ?: "Unknown"}"
                Text(sizeLabel, color = FluxColors.TextSecondary, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                val speed = if (task.state == DownloadState.DOWNLOADING) {
                    "${formatBytes(task.currentSpeedBps)}/s · ${task.activeWorkers}w"
                } else {
                    "avg ${formatBytes(task.averageSpeedBps)}/s"
                }
                Text(speed, color = FluxColors.LiveSpeed, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }

            if (task.etaSeconds != null && task.state == DownloadState.DOWNLOADING) {
                Text(
                    text = "ETA ${task.etaSeconds}s",
                    color = FluxColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
            }

            if (!task.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(task.lastError!!, color = FluxColors.Danger, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                when (task.state) {
                    DownloadState.DOWNLOADING, DownloadState.RESOLVING, DownloadState.QUEUED -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = "Pause", tint = FluxColors.TextPrimary)
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = FluxColors.Warning)
                        }
                    }
                    DownloadState.PAUSED, DownloadState.WAITING_FOR_NETWORK, DownloadState.WAITING_FOR_STORAGE -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume", tint = FluxColors.Primary)
                        }
                    }
                    DownloadState.FAILED, DownloadState.CANCELLED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Retry", tint = FluxColors.Primary)
                        }
                    }
                    DownloadState.COMPLETED -> {
                        IconButton(onClick = onOpen) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = "Open", tint = FluxColors.LiveSpeed)
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share", tint = FluxColors.TextPrimary)
                        }
                    }
                    else -> Unit
                }
                IconButton(onClick = onDeleteRequest) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = FluxColors.Danger)
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
