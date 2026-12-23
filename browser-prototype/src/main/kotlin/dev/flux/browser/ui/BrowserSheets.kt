package dev.flux.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flux.browser.core.BrowserDownloadRequest
import dev.flux.browser.ui.theme.BrowserColors
import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.DownloadTask

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadConfirmSheet(
    request: BrowserDownloadRequest,
    onDismiss: () -> Unit,
    onConfirm: (includeHeaders: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var includeHeaders by remember(request.url) { mutableStateOf(true) }

    val forwardedLabels = buildList {
        if (request.hasCookies) add("Cookie")
        if (request.hasUserAgent) add("User-Agent")
        if (request.hasReferer) add("Referer")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BrowserColors.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = BrowserColors.Primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Send to Flux OkHttp Engine",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BrowserColors.TextPrimary
                )
            }

            Spacer(Modifier.height(14.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = BrowserColors.CardElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = request.suggestedFileName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = BrowserColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = request.displayHost,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = BrowserColors.LiveSpeed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    val meta = buildList {
                        request.mimeType?.let { add(it) }
                        request.contentLength?.let { add(formatBytes(it)) }
                    }.joinToString(" · ").ifBlank { "Size resolved on probe" }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = BrowserColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Include session headers",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrowserColors.TextPrimary
                    )
                    Text(
                        text = if (forwardedLabels.isEmpty()) {
                            "No session headers captured for this link."
                        } else {
                            "Kept in memory only: ${forwardedLabels.joinToString(", ")}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = BrowserColors.TextSecondary
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = includeHeaders && forwardedLabels.isNotEmpty(),
                    enabled = forwardedLabels.isNotEmpty(),
                    onCheckedChange = { includeHeaders = it }
                )
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(includeHeaders && forwardedLabels.isNotEmpty()) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = BrowserColors.Primary)
                ) {
                    Text("Download")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsQueueSheet(
    tasks: List<DownloadTask>,
    onDismiss: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BrowserColors.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "OkHttp Engine Queue (${tasks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BrowserColors.TextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close queue")
                }
            }

            if (tasks.isEmpty()) {
                Text(
                    text = "No transfers queued yet. Tap a download link in any tab to test handoff.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrowserColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        PrototypeTaskCard(
                            task = task,
                            onPause = { onPause(task.id) },
                            onResume = { onResume(task.id) },
                            onCancel = { onCancel(task.id) },
                            onRemove = { onRemove(task.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrototypeTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = BrowserColors.CardElevated),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = BrowserColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val speedText = if (task.state == DownloadState.DOWNLOADING) {
                        " · ${formatSpeed(task.currentSpeedBps)}"
                    } else {
                        ""
                    }
                    val sizeText = task.totalBytes?.let { "${formatBytes(task.writtenBytes)} / ${formatBytes(it)}" }
                        ?: formatBytes(task.writtenBytes)
                    Text(
                        text = "${task.state.name}$speedText · $sizeText",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = when (task.state) {
                            DownloadState.DOWNLOADING -> BrowserColors.LiveSpeed
                            DownloadState.FAILED -> BrowserColors.Danger
                            DownloadState.COMPLETED -> BrowserColors.Primary
                            else -> BrowserColors.TextSecondary
                        }
                    )
                }

                when {
                    task.state.isActive || task.state == DownloadState.QUEUED -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = "Pause")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel")
                        }
                    }

                    task.state == DownloadState.PAUSED || task.state == DownloadState.FAILED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume")
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove")
                        }
                    }

                    else -> {
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }

            if (task.state.isActive) {
                Spacer(Modifier.height(6.dp))
                val fraction = task.progressFraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = BrowserColors.Primary,
                        trackColor = BrowserColors.Border
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = BrowserColors.Primary,
                        trackColor = BrowserColors.Border
                    )
                }
            }

            if (!task.lastError.isNullOrBlank() && task.state == DownloadState.FAILED) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.lastError!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = BrowserColors.Danger,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ClearSessionDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BrowserColors.Card,
        title = { Text("Clear browser session?", color = BrowserColors.TextPrimary) },
        text = {
            Text(
                "Removes all cookies, cache, WebStorage, and closes all open tabs back to a fresh Tab 1.",
                color = BrowserColors.TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = BrowserColors.Danger)
            ) {
                Text("Clear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatSpeed(bps: Long): String = "${formatBytes(bps)}/s"
