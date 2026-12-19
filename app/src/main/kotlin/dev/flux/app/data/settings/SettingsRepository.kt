package dev.flux.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.flux.engine.model.AdaptiveMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.fluxDataStore: DataStore<Preferences> by preferencesDataStore(name = "flux_settings")

data class FluxSettings(
    val adaptiveMode: AdaptiveMode = AdaptiveMode.AUTO,
    val maxSimultaneousDownloads: Int = 1,
    val customDestinationUri: String? = null,
    val wifiOnly: Boolean = false,
    val globalSpeedLimitKbps: Long = 0L,
    val autoRetry: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val learningEnabled: Boolean = true
) {
    val globalSpeedLimitBps: Long get() = globalSpeedLimitKbps * 1024L
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val ADAPTIVE_MODE = stringPreferencesKey("adaptive_mode")
        val MAX_SIMULTANEOUS = intPreferencesKey("max_simultaneous_downloads")
        val DEST_URI = stringPreferencesKey("custom_destination_uri")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val SPEED_LIMIT_KBPS = longPreferencesKey("global_speed_limit_kbps")
        val AUTO_RETRY = booleanPreferencesKey("auto_retry")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val LEARNING = booleanPreferencesKey("learning_enabled")
    }

    val settingsFlow: Flow<FluxSettings> = context.fluxDataStore.data.map { prefs ->
        FluxSettings(
            adaptiveMode = prefs[Keys.ADAPTIVE_MODE]?.let {
                runCatching { AdaptiveMode.valueOf(it) }.getOrNull()
            } ?: AdaptiveMode.AUTO,
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS] ?: 1).coerceIn(1, 6),
            customDestinationUri = prefs[Keys.DEST_URI],
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            globalSpeedLimitKbps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0L).coerceAtLeast(0L),
            autoRetry = prefs[Keys.AUTO_RETRY] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            learningEnabled = prefs[Keys.LEARNING] ?: true
        )
    }

    suspend fun update(transform: (FluxSettings) -> FluxSettings) {
        context.fluxDataStore.edit { prefs ->
            val current = FluxSettings(
                adaptiveMode = prefs[Keys.ADAPTIVE_MODE]?.let {
                    runCatching { AdaptiveMode.valueOf(it) }.getOrNull()
                } ?: AdaptiveMode.AUTO,
                maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS] ?: 1).coerceIn(1, 6),
                customDestinationUri = prefs[Keys.DEST_URI],
                wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
                globalSpeedLimitKbps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0L).coerceAtLeast(0L),
                autoRetry = prefs[Keys.AUTO_RETRY] ?: true,
                notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
                learningEnabled = prefs[Keys.LEARNING] ?: true
            )
            val updated = transform(current)
            prefs[Keys.ADAPTIVE_MODE] = updated.adaptiveMode.name
            prefs[Keys.MAX_SIMULTANEOUS] = updated.maxSimultaneousDownloads.coerceIn(1, 6)
            if (updated.customDestinationUri != null) {
                prefs[Keys.DEST_URI] = updated.customDestinationUri
            } else {
                prefs.remove(Keys.DEST_URI)
            }
            prefs[Keys.WIFI_ONLY] = updated.wifiOnly
            prefs[Keys.SPEED_LIMIT_KBPS] = updated.globalSpeedLimitKbps.coerceAtLeast(0L)
            prefs[Keys.AUTO_RETRY] = updated.autoRetry
            prefs[Keys.NOTIFICATIONS] = updated.notificationsEnabled
            prefs[Keys.LEARNING] = updated.learningEnabled
        }
    }
}
