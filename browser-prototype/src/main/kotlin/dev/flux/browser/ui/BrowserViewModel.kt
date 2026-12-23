package dev.flux.browser.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.flux.browser.BrowserPrototypeApplication
import dev.flux.browser.core.BrowserDownloadRequest
import dev.flux.browser.core.BrowserTabManager
import dev.flux.browser.core.BrowserTabsSnapshot
import dev.flux.browser.core.BrowserUrlHelper
import dev.flux.browser.core.NavigationDecision
import dev.flux.browser.core.TabOpenResult
import dev.flux.engine.model.DownloadTask
import dev.flux.engine.resolve.FluxResolve
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class BrowserCommand {
    data class LoadUrl(val tabId: String, val url: String) : BrowserCommand()
    data class GoBack(val tabId: String) : BrowserCommand()
    data class GoForward(val tabId: String) : BrowserCommand()
    data class Reload(val tabId: String) : BrowserCommand()
    data class Stop(val tabId: String) : BrowserCommand()
    data class DestroyTab(val tabId: String) : BrowserCommand()
    data object ClearAllWebData : BrowserCommand()
}

data class BrowserUiEvent(
    val message: String,
    val openQueueAction: Boolean = false
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BrowserPrototypeApplication
    private val bridge = app.downloadBridge
    private val tabManager = BrowserTabManager()

    private val _tabsSnapshot = MutableStateFlow(tabManager.initialSnapshot())
    val tabsSnapshot: StateFlow<BrowserTabsSnapshot> = _tabsSnapshot.asStateFlow()

    val tasks: StateFlow<List<DownloadTask>> = bridge.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _pendingDownload = MutableStateFlow<BrowserDownloadRequest?>(null)
    val pendingDownload: StateFlow<BrowserDownloadRequest?> = _pendingDownload.asStateFlow()

    private val _warningMessage = MutableStateFlow<String?>(null)
    val warningMessage: StateFlow<String?> = _warningMessage.asStateFlow()

    private val _isQueueSheetVisible = MutableStateFlow(false)
    val isQueueSheetVisible: StateFlow<Boolean> = _isQueueSheetVisible.asStateFlow()

    private val _showClearSessionDialog = MutableStateFlow(false)
    val showClearSessionDialog: StateFlow<Boolean> = _showClearSessionDialog.asStateFlow()

    private val _commands = MutableSharedFlow<BrowserCommand>(extraBufferCapacity = 32)
    val commands: SharedFlow<BrowserCommand> = _commands.asSharedFlow()

    private val _events = MutableSharedFlow<BrowserUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<BrowserUiEvent> = _events.asSharedFlow()

    fun openNewTab() {
        when (val result = tabManager.openNewTab(_tabsSnapshot.value)) {
            is TabOpenResult.Opened -> {
                _tabsSnapshot.value = result.snapshot
                _warningMessage.value = null
            }

            is TabOpenResult.LimitReached -> {
                _warningMessage.value = "Tab limit reached (${BrowserTabManager.MAX_TABS}/${BrowserTabManager.MAX_TABS}). Close a tab to open another."
            }
        }
    }

    fun selectTab(tabId: String) {
        _tabsSnapshot.value = tabManager.selectTab(_tabsSnapshot.value, tabId)
        _warningMessage.value = null
    }

    fun closeTab(tabId: String) {
        val result = tabManager.closeTab(_tabsSnapshot.value, tabId)
        _tabsSnapshot.value = result.snapshot
        _commands.tryEmit(BrowserCommand.DestroyTab(result.closedTabId))
        _warningMessage.value = null
    }

    fun onAddressInputChanged(value: String) {
        val activeId = _tabsSnapshot.value.activeTabId
        _tabsSnapshot.value = tabManager.updateTab(_tabsSnapshot.value, activeId) {
            it.copy(addressInput = value)
        }
    }

    fun submitAddressBar() {
        val active = _tabsSnapshot.value.activeTab
        when (val decision = BrowserUrlHelper.normalizeInput(active.addressInput)) {
            is NavigationDecision.AllowHttps -> {
                _warningMessage.value = null
                _tabsSnapshot.value = tabManager.updateTab(_tabsSnapshot.value, active.id) {
                    it.copy(
                        addressInput = decision.url,
                        url = decision.url,
                        isLoading = true,
                        progress = 10,
                        isSecureHttps = true
                    )
                }
                _commands.tryEmit(BrowserCommand.LoadUrl(active.id, decision.url))
            }

            is NavigationDecision.Block -> {
                _warningMessage.value = decision.reason
            }
        }
    }

    fun goBack() {
        val active = _tabsSnapshot.value.activeTab
        if (active.canGoBack) {
            _commands.tryEmit(BrowserCommand.GoBack(active.id))
        }
    }

    fun goForward() {
        val active = _tabsSnapshot.value.activeTab
        if (active.canGoForward) {
            _commands.tryEmit(BrowserCommand.GoForward(active.id))
        }
    }

    fun reloadOrStop() {
        val active = _tabsSnapshot.value.activeTab
        if (active.isLoading) {
            _commands.tryEmit(BrowserCommand.Stop(active.id))
        } else if (!active.url.isNullOrBlank()) {
            _commands.tryEmit(BrowserCommand.Reload(active.id))
        }
    }

    fun onPageStarted(tabId: String, url: String) {
        _tabsSnapshot.update { snapshot ->
            tabManager.updateTab(snapshot, tabId) { tab ->
                tab.copy(
                    url = url,
                    addressInput = url,
                    isLoading = true,
                    progress = 10,
                    isSecureHttps = url.startsWith("https://", ignoreCase = true)
                )
            }
        }
    }

    fun onPageFinished(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        _tabsSnapshot.update { snapshot ->
            tabManager.updateTab(snapshot, tabId) { tab ->
                tab.copy(
                    url = url,
                    addressInput = url,
                    isLoading = false,
                    progress = 100,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    isSecureHttps = url.startsWith("https://", ignoreCase = true)
                )
            }
        }
    }

    fun onHistoryUpdated(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        _tabsSnapshot.update { snapshot ->
            tabManager.updateTab(snapshot, tabId) { tab ->
                tab.copy(canGoBack = canGoBack, canGoForward = canGoForward)
            }
        }
    }

    fun onProgressChanged(tabId: String, progress: Int) {
        val clamped = progress.coerceIn(0, 100)
        _tabsSnapshot.update { snapshot ->
            tabManager.updateTab(snapshot, tabId) { tab ->
                tab.copy(progress = clamped, isLoading = clamped < 100)
            }
        }
    }

    fun onTitleChanged(tabId: String, title: String?) {
        val clean = title?.trim().orEmpty()
        if (clean.isEmpty()) return
        _tabsSnapshot.update { snapshot ->
            tabManager.updateTab(snapshot, tabId) { tab ->
                tab.copy(title = clean)
            }
        }
    }

    fun onNavigationBlocked(reason: String) {
        _warningMessage.value = reason
    }

    fun dismissWarning() {
        _warningMessage.value = null
    }

    fun onDownloadIntercepted(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        referer: String?,
        cookieHeader: String?
    ) {
        when (val check = BrowserUrlHelper.validateNavigationUrl(url)) {
            is NavigationDecision.Block -> {
                _warningMessage.value = check.reason
                return
            }

            is NavigationDecision.AllowHttps -> {
                val safeName = FluxResolve.sanitizeFileName(
                    FluxResolve.extractFileName(contentDisposition, check.url, mimeType)
                )
                _pendingDownload.value = BrowserDownloadRequest(
                    url = check.url,
                    suggestedFileName = safeName,
                    mimeType = mimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() },
                    contentLength = contentLength.takeIf { it > 0L },
                    userAgent = userAgent,
                    referer = referer,
                    cookieHeader = cookieHeader
                )
            }
        }
    }

    fun sendCurrentPageToDownloader(cookieProvider: (String) -> String?, userAgentProvider: () -> String?) {
        val active = _tabsSnapshot.value.activeTab
        val currentUrl = active.url
        if (currentUrl.isNullOrBlank()) {
            _warningMessage.value = "Open an HTTPS page before sending it to the downloader."
            return
        }
        onDownloadIntercepted(
            url = currentUrl,
            userAgent = userAgentProvider(),
            contentDisposition = null,
            mimeType = null,
            contentLength = -1L,
            referer = currentUrl,
            cookieHeader = cookieProvider(currentUrl)
        )
    }

    fun dismissPendingDownload() {
        _pendingDownload.value = null
    }

    fun confirmPendingDownload(includeHeaders: Boolean) {
        val request = _pendingDownload.value ?: return
        _pendingDownload.value = null
        viewModelScope.launch {
            runCatching {
                bridge.enqueue(request, includeHeaders = includeHeaders)
            }.onSuccess { task ->
                _events.tryEmit(
                    BrowserUiEvent(
                        message = "Queued ${task.fileName}",
                        openQueueAction = true
                    )
                )
            }.onFailure { err ->
                _warningMessage.value = err.message ?: "Failed to queue download."
            }
        }
    }

    fun showQueueSheet() {
        _isQueueSheetVisible.value = true
    }

    fun hideQueueSheet() {
        _isQueueSheetVisible.value = false
    }

    fun pauseDownload(taskId: String) {
        viewModelScope.launch { bridge.pause(taskId) }
    }

    fun resumeDownload(taskId: String) {
        viewModelScope.launch { bridge.resume(taskId) }
    }

    fun cancelDownload(taskId: String) {
        viewModelScope.launch { bridge.cancel(taskId) }
    }

    fun removeDownload(taskId: String) {
        viewModelScope.launch { bridge.remove(taskId) }
    }

    fun requestClearSession() {
        _showClearSessionDialog.value = true
    }

    fun dismissClearSession() {
        _showClearSessionDialog.value = false
    }

    fun confirmClearSession() {
        _showClearSessionDialog.value = false
        val oldIds = _tabsSnapshot.value.tabs.map { it.id }
        oldIds.forEach { _commands.tryEmit(BrowserCommand.DestroyTab(it)) }
        _commands.tryEmit(BrowserCommand.ClearAllWebData)
        _tabsSnapshot.value = tabManager.resetToSingleBlankTab()
        _warningMessage.value = null
        _events.tryEmit(BrowserUiEvent("Cleared cookies, cache, and all tabs."))
    }
}
