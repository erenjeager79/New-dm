package dev.flux.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.flux.app.FluxApplication
import dev.flux.app.data.settings.FluxSettings
import dev.flux.app.service.FluxDownloadService
import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.model.AdaptiveMode
import dev.flux.engine.model.DownloadTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FluxViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FluxApplication

    val tasks: StateFlow<List<DownloadTask>> = app.controller.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val benchmarks: StateFlow<List<BenchmarkRecord>> = app.controller.observeBenchmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<FluxSettings> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FluxSettings())

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun enqueueUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            _statusBanner.value = "Enter or paste a valid HTTP/HTTPS URL."
            return
        }
        viewModelScope.launch {
            runCatching {
                app.controller.enqueue(trimmed, adaptiveMode = settings.value.adaptiveMode)
                if (settings.value.notificationsEnabled) {
                    FluxDownloadService.start(app)
                }
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Invalid download URL."
            }.onSuccess {
                _statusBanner.value = null
            }
        }
    }

    fun enqueueBatch(rawText: String) {
        val urls = rawText.lines().map { it.trim() }.filter { it.startsWith("http://") || it.startsWith("https://") }
        if (urls.isEmpty()) {
            _statusBanner.value = "No valid HTTP/HTTPS URLs found in batch input."
            return
        }
        viewModelScope.launch {
            urls.forEach { url ->
                runCatching {
                    app.controller.enqueue(url, adaptiveMode = settings.value.adaptiveMode)
                }
            }
            if (settings.value.notificationsEnabled) {
                FluxDownloadService.start(app)
            }
            _statusBanner.value = "Queued ${urls.size} download(s)."
        }
    }

    fun pause(id: String) { viewModelScope.launch { app.controller.pause(id) } }
    fun resume(id: String) {
        viewModelScope.launch {
            app.controller.resume(id)
            if (settings.value.notificationsEnabled) FluxDownloadService.start(app)
        }
    }
    fun retry(id: String) = resume(id)
    fun cancel(id: String) { viewModelScope.launch { app.controller.cancel(id, deletePartial = true) } }
    fun removeRecord(id: String, deleteFile: Boolean) {
        viewModelScope.launch { app.controller.removeRecord(id, deleteTempFile = deleteFile) }
    }

    fun updateAdaptiveMode(mode: AdaptiveMode) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(adaptiveMode = mode) } }
    }

    fun updateMaxSimultaneous(count: Int) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(maxSimultaneousDownloads = count) } }
    }

    fun updateWifiOnly(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(wifiOnly = enabled) } }
    }

    fun updateSpeedLimitKbps(kbps: Long) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(globalSpeedLimitKbps = kbps) } }
    }

    fun updateAutoRetry(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(autoRetry = enabled) } }
    }

    fun updateNotifications(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(notificationsEnabled = enabled) } }
    }

    fun updateLearning(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(learningEnabled = enabled) } }
    }

    fun updateCustomDestination(uri: String?) {
        viewModelScope.launch { app.settingsRepository.update { it.copy(customDestinationUri = uri) } }
    }

    fun resetLearnedProfiles() {
        viewModelScope.launch {
            app.learn.resetAll()
            _statusBanner.value = "Cleared all learned performance profiles."
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun buildRedactedDiagnosticReport(): String {
        val recent = benchmarks.value.take(20)
        return "[" + recent.joinToString(",") { it.toRedactedJson() } + "]"
    }
}
