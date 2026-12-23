package dev.flux.browser.core

/**
 * Pure-Kotlin state snapshot for a single browser tab.
 */
data class BrowserTabState(
    val id: String,
    val title: String = "New Tab",
    val url: String? = null,
    val addressInput: String = "",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecureHttps: Boolean = false
) {
    val label: String
        get() = when {
            title.isNotBlank() && title != "New Tab" -> title
            !url.isNullOrBlank() -> BrowserUrlHelper.safeDisplayHost(url)
            else -> "New Tab"
        }
}

data class BrowserTabsSnapshot(
    val tabs: List<BrowserTabState>,
    val activeTabId: String
) {
    val activeTab: BrowserTabState
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    val canOpenNewTab: Boolean
        get() = tabs.size < BrowserTabManager.MAX_TABS

    val countLabel: String
        get() = "${tabs.size}/${BrowserTabManager.MAX_TABS}"
}

sealed class TabOpenResult {
    data class Opened(val tab: BrowserTabState, val snapshot: BrowserTabsSnapshot) : TabOpenResult()
    data class LimitReached(val snapshot: BrowserTabsSnapshot) : TabOpenResult()
}

data class TabCloseResult(
    val closedTabId: String,
    val replacementTabId: String?,
    val snapshot: BrowserTabsSnapshot
)

/**
 * Deterministic, pure-Kotlin controller managing up to [MAX_TABS] concurrent browser tabs.
 */
class BrowserTabManager(
    private val idGenerator: (() -> String)? = null
) {
    private var seq = 0

    private fun nextId(): String {
        seq += 1
        return idGenerator?.invoke() ?: "tab-$seq"
    }

    fun initialSnapshot(): BrowserTabsSnapshot {
        val first = BrowserTabState(id = nextId())
        return BrowserTabsSnapshot(tabs = listOf(first), activeTabId = first.id)
    }

    fun openNewTab(current: BrowserTabsSnapshot, initialUrl: String? = null): TabOpenResult {
        if (current.tabs.size >= MAX_TABS) {
            return TabOpenResult.LimitReached(current)
        }
        val cleanUrl = initialUrl?.takeIf { it.isNotBlank() }
        val newTab = BrowserTabState(
            id = nextId(),
            url = cleanUrl,
            addressInput = cleanUrl.orEmpty(),
            isSecureHttps = cleanUrl?.startsWith("https://", ignoreCase = true) == true
        )
        return TabOpenResult.Opened(
            tab = newTab,
            snapshot = BrowserTabsSnapshot(
                tabs = current.tabs + newTab,
                activeTabId = newTab.id
            )
        )
    }

    fun selectTab(current: BrowserTabsSnapshot, tabId: String): BrowserTabsSnapshot {
        if (current.tabs.none { it.id == tabId }) return current
        return current.copy(activeTabId = tabId)
    }

    fun closeTab(current: BrowserTabsSnapshot, tabId: String): TabCloseResult {
        val idx = current.tabs.indexOfFirst { it.id == tabId }
        if (idx == -1) {
            return TabCloseResult(closedTabId = tabId, replacementTabId = null, snapshot = current)
        }
        if (current.tabs.size == 1) {
            val fresh = BrowserTabState(id = nextId())
            return TabCloseResult(
                closedTabId = tabId,
                replacementTabId = fresh.id,
                snapshot = BrowserTabsSnapshot(tabs = listOf(fresh), activeTabId = fresh.id)
            )
        }
        val remaining = current.tabs.toMutableList().apply { removeAt(idx) }
        val nextActiveId = if (current.activeTabId == tabId) {
            val neighborIdx = idx.coerceAtMost(remaining.lastIndex)
            remaining[neighborIdx].id
        } else {
            current.activeTabId
        }
        return TabCloseResult(
            closedTabId = tabId,
            replacementTabId = null,
            snapshot = BrowserTabsSnapshot(tabs = remaining, activeTabId = nextActiveId)
        )
    }

    fun updateTab(
        current: BrowserTabsSnapshot,
        tabId: String,
        transform: (BrowserTabState) -> BrowserTabState
    ): BrowserTabsSnapshot {
        if (current.tabs.none { it.id == tabId }) return current
        return current.copy(
            tabs = current.tabs.map { tab -> if (tab.id == tabId) transform(tab) else tab }
        )
    }

    fun resetToSingleBlankTab(): BrowserTabsSnapshot = initialSnapshot()

    companion object {
        const val MAX_TABS: Int = 5
    }
}
