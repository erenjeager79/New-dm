package dev.flux.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.flux.app.data.settings.FluxSettings
import dev.flux.app.ui.theme.FluxColors
import dev.flux.engine.model.AdaptiveMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    settings: FluxSettings,
    onAdaptiveMode: (AdaptiveMode) -> Unit,
    onMaxSimultaneous: (Int) -> Unit,
    onPickFolder: () -> Unit,
    onClearFolder: () -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onSpeedLimitKbps: (Long) -> Unit,
    onAutoRetry: (Boolean) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onLearning: (Boolean) -> Unit,
    onResetProfiles: () -> Unit
) {
    var speedLimitDraft by remember(settings.globalSpeedLimitKbps) {
        mutableStateOf(if (settings.globalSpeedLimitKbps == 0L) "" else settings.globalSpeedLimitKbps.toString())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = FluxColors.TextPrimary
        )

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Performance Mode", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdaptiveMode.entries.forEach { mode ->
                        val label = mode.fixedWorkers?.let { "$it Workers" } ?: "AUTO"
                        FilterChip(
                            selected = settings.adaptiveMode == mode,
                            onClick = { onAdaptiveMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Simultaneous Files (default 1)", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 4).forEach { count ->
                        FilterChip(
                            selected = settings.maxSimultaneousDownloads == count,
                            onClick = { onMaxSimultaneous(count) },
                            label = { Text("$count") }
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Destination Folder", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = settings.customDestinationUri ?: "Default: Downloads/Flux (MediaStore)",
                    color = FluxColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickFolder) { Text("Choose SAF Folder") }
                    if (settings.customDestinationUri != null) {
                        OutlinedButton(onClick = onClearFolder) { Text("Use Default") }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingToggle("Wi-Fi Only", settings.wifiOnly, onWifiOnly)
                SettingToggle("Automatic Retry", settings.autoRetry, onAutoRetry)
                SettingToggle("Notifications", settings.notificationsEnabled, onNotifications)
                SettingToggle("Local Performance Learning", settings.learningEnabled, onLearning)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Global Speed Limit (KB/s, empty = unlimited)", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = speedLimitDraft,
                        onValueChange = { speedLimitDraft = it.filter(Char::isDigit) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("KB/s") }
                    )
                    Button(onClick = { onSpeedLimitKbps(speedLimitDraft.toLongOrNull() ?: 0L) }) {
                        Text("Apply")
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = FluxColors.Card)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Transport & Learning Profiles", color = FluxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Active transport: OkHttp (HTTP/2 + HTTP/1.1). Cronet evaluation is scheduled for Checkpoint G.",
                    color = FluxColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onResetProfiles) {
                    Text("Reset Learned Profiles")
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = FluxColors.TextPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
