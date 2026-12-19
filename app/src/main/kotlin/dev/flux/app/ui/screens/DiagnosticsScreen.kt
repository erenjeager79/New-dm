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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.flux.app.ui.theme.FluxColors
import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.model.DownloadTask

@Composable
fun DiagnosticsScreen(
    modifier: Modifier = Modifier,
    tasks: List<DownloadTask>,
    benchmarks: List<BenchmarkRecord>,
    onExportReport: () -> Unit
) {
    val active = tasks.firstOrNull { it.state.isActive } ?: tasks.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "Diagnostics",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = FluxColors.TextPrimary
            )
            Button(onClick = onExportReport) {
                Text("Export Report")
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = FluxColors.Card)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Latest Transfer Stage", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                if (active == null) {
                    Text("No transfers recorded yet.", color = FluxColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                } else {
                    MetricLine("State", active.state.name)
                    MetricLine("Transport / Protocol", "${active.transport.name} / ${active.negotiatedProtocol ?: "—"}")
                    MetricLine("Active Workers", "${active.activeWorkers}")
                    MetricLine("Current / Avg Speed", "${formatBps(active.currentSpeedBps)} / ${formatBps(active.averageSpeedBps)}")
                    MetricLine("TTFB", active.ttfbMs?.let { "${it} ms" } ?: "—")
                    MetricLine("Resolve / Transfer / Verify / Publish",
                        "${active.resolveDurationMs ?: "—"} / ${active.transferDurationMs ?: "—"} / ${active.verifyDurationMs ?: "—"} / ${active.publishDurationMs ?: "—"} ms")
                    MetricLine("Retries", "${active.retryCount}")
                }
            }
        }

        Text("Benchmark History", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)

        if (benchmarks.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = FluxColors.Card)
            ) {
                Text(
                    "Completed transfers record monotonic-clock metrics here automatically.",
                    modifier = Modifier.padding(14.dp),
                    color = FluxColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(benchmarks, key = { "${it.taskId}-${it.timestampMs}" }) { rec ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = FluxColors.Card)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(rec.status.name, color = FluxColors.LiveSpeed, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                            MetricLine("Useful Bytes", "${rec.verifiedUsefulBytes} B")
                            MetricLine("Avg Useful Speed", formatBps(rec.averageUsefulSpeedBps))
                            MetricLine("Peak Speed", formatBps(rec.peakSpeedBps))
                            MetricLine("Total Time", "${rec.totalElapsedDurationMs} ms")
                            MetricLine("Workers History", rec.workerCountHistory.joinToString(" → ").ifBlank { "—" })
                            MetricLine("Discarded / Retries", "${rec.discardedBytes} B / ${rec.retryCount}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = FluxColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(value, color = FluxColors.TextPrimary, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

private fun formatBps(bps: Long): String = when {
    bps >= 1_048_576L -> String.format("%.2f MB/s", bps / 1_048_576.0)
    bps >= 1024L -> String.format("%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}
