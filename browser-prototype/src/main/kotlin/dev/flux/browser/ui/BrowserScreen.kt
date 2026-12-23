package dev.flux.browser.ui

import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.flux.browser.core.BrowserTabManager
import dev.flux.browser.core.BrowserTabState
import dev.flux.browser.core.BrowserTabsSnapshot
import dev.flux.browser.ui.theme.BrowserColors
import dev.flux.engine.model.DownloadState

@Composable
fun BrowserScreen(viewModel: BrowserViewModel) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snapshot by viewModel.tabsSnapshot.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val pendingDownload by viewModel.pendingDownload.collectAsStateWithLifecycle()
    val warningMessage by viewModel.warningMessage.collectAsStateWithLifecycle()
    val isQueueSheetVisible by viewModel.isQueueSheetVisible.collectAsStateWithLifecycle()
    val showClearDialog by viewModel.showClearSessionDialog.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val webViews = remember { mutableMapOf<String, WebView>() }

    val callbacks = remember(viewModel) {
        object : TabWebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String) = viewModel.onPageStarted(tabId, url)
            override fun onPageFinished(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) =
                viewModel.onPageFinished(tabId, url, canGoBack, canGoForward)
            override fun onHistoryUpdated(tabId: String, canGoBack: Boolean, canGoForward: Boolean) =
                viewModel.onHistoryUpdated(tabId, canGoBack, canGoForward)
            override fun onProgressChanged(tabId: String, progress: Int) =
                viewModel.onProgressChanged(tabId, progress)
            override fun onTitleChanged(tabId: String, title: String?) =
                viewModel.onTitleChanged(tabId, title)
            override fun onNavigationBlocked(reason: String) =
                viewModel.onNavigationBlocked(reason)
            override fun onDownloadIntercepted(
                url: String,
                userAgent: String?,
                contentDisposition: String?,
                mimeType: String?,
                contentLength: Long,
                referer: String?,
                cookieHeader: String?
            ) = viewModel.onDownloadIntercepted(
                url, userAgent, contentDisposition, mimeType, contentLength, referer, cookieHeader
            )
        }
    }

    fun getOrCreateWebView(tabId: String): WebView =
        webViews.getOrPut(tabId) {
            HardenedWebViewFactory.create(context, tabId, callbacks)
        }

    fun destroyWebView(tabId: String) {
        webViews.remove(tabId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViews.keys.toList().forEach { destroyWebView(it) }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.commands.collect { cmd ->
            when (cmd) {
                is BrowserCommand.LoadUrl -> getOrCreateWebView(cmd.tabId).loadUrl(cmd.url)
                is BrowserCommand.GoBack -> webViews[cmd.tabId]?.goBack()
                is BrowserCommand.GoForward -> webViews[cmd.tabId]?.goForward()
                is BrowserCommand.Reload -> webViews[cmd.tabId]?.reload()
                is BrowserCommand.Stop -> webViews[cmd.tabId]?.stopLoading()
                is BrowserCommand.DestroyTab -> destroyWebView(cmd.tabId)
                BrowserCommand.ClearAllWebData -> {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                    WebView(context).apply {
                        clearCache(true)
                        clearHistory()
                        destroy()
                    }
                }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = if (event.openQueueAction) "Queue" else null,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && event.openQueueAction) {
                viewModel.showQueueSheet()
            }
        }
    }

    val activeTab = snapshot.activeTab
    val activeTransferCount = tasks.count { it.state.isActive || it.state == DownloadState.QUEUED }

    BackHandler(enabled = activeTab.canGoBack) {
        viewModel.goBack()
    }

    Scaffold(
        containerColor = BrowserColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 1. Minimalist 5-Tab Strip
            TabStripBar(
                snapshot = snapshot,
                onSelectTab = {
                    focusManager.clearFocus()
                    viewModel.selectTab(it)
                },
                onCloseTab = viewModel::closeTab,
                onNewTab = {
                    focusManager.clearFocus()
                    viewModel.openNewTab()
                }
            )

            // 2. Compact Address / Search Bar
            AddressBar(
                tab = activeTab,
                onValueChange = viewModel::onAddressInputChanged,
                onSubmit = {
                    focusManager.clearFocus()
                    viewModel.submitAddressBar()
                },
                onClear = { viewModel.onAddressInputChanged("") },
                onReloadOrStop = viewModel::reloadOrStop
            )

            // 3. Linear loading indicator
            if (activeTab.isLoading) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(0, 100) / 100f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = BrowserColors.Primary,
                    trackColor = BrowserColors.Border
                )
            } else {
                HorizontalDivider(thickness = 1.dp, color = BrowserColors.Border)
            }

            // 4. Dismissible Warning Banner (HTTPS-only / Scheme / SSL / Tab Cap)
            if (warningMessage != null) {
                Surface(
                    color = BrowserColors.Warning.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = BrowserColors.Warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = warningMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = BrowserColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = viewModel::dismissWarning,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss warning",
                                tint = BrowserColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 5. Viewport (Clean Start Surface OR Active Sandboxed WebView)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(BrowserColors.Background)
            ) {
                if (activeTab.url.isNullOrBlank()) {
                    StartSurface(tabCountLabel = snapshot.countLabel)
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { container ->
                            val target = getOrCreateWebView(activeTab.id)
                            val currentlyAttached = container.getChildAt(0) as? WebView
                            if (currentlyAttached !== target) {
                                currentlyAttached?.onPause()
                                container.removeAllViews()
                                (target.parent as? ViewGroup)?.removeView(target)
                                container.addView(
                                    target,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                                target.onResume()
                            }
                        }
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = BrowserColors.Border)

            // 6. Compact Bottom Control Bar
            BottomBrowserBar(
                canGoBack = activeTab.canGoBack,
                canGoForward = activeTab.canGoForward,
                hasActiveUrl = !activeTab.url.isNullOrBlank(),
                activeTransferCount = activeTransferCount,
                onBack = viewModel::goBack,
                onForward = viewModel::goForward,
                onSendCurrentUrl = {
                    val activeWebView = webViews[activeTab.id]
                    viewModel.sendCurrentPageToDownloader(
                        cookieProvider = { url -> runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull() },
                        userAgentProvider = { activeWebView?.settings?.userAgentString }
                    )
                },
                onOpenQueue = viewModel::showQueueSheet,
                onClearSession = viewModel::requestClearSession
            )
        }
    }

    pendingDownload?.let { request ->
        DownloadConfirmSheet(
            request = request,
            onDismiss = viewModel::dismissPendingDownload,
            onConfirm = viewModel::confirmPendingDownload
        )
    }

    if (isQueueSheetVisible) {
        DownloadsQueueSheet(
            tasks = tasks,
            onDismiss = viewModel::hideQueueSheet,
            onPause = viewModel::pauseDownload,
            onResume = viewModel::resumeDownload,
            onCancel = viewModel::cancelDownload,
            onRemove = viewModel::removeDownload
        )
    }

    if (showClearDialog) {
        ClearSessionDialog(
            onDismiss = viewModel::dismissClearSession,
            onConfirm = viewModel::confirmClearSession
        )
    }
}

@Composable
private fun TabStripBar(
    snapshot: BrowserTabsSnapshot,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit
) {
    Surface(color = BrowserColors.Card, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(end = 6.dp)
            ) {
                items(snapshot.tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == snapshot.activeTabId
                    Surface(
                        color = if (isSelected) BrowserColors.CardElevated else BrowserColors.Background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) BrowserColors.Primary else BrowserColors.Border
                        ),
                        modifier = Modifier
                            .widthIn(min = 96.dp, max = 148.dp)
                            .clickable { onSelectTab(tab.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (tab.isSecureHttps) Icons.Outlined.Lock else Icons.Outlined.Public,
                                contentDescription = null,
                                tint = if (tab.isSecureHttps) BrowserColors.LiveSpeed else BrowserColors.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) BrowserColors.TextPrimary else BrowserColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onCloseTab(tab.id) },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close tab",
                                    tint = BrowserColors.TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = snapshot.countLabel,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = if (snapshot.canOpenNewTab) BrowserColors.TextSecondary else BrowserColors.Warning,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            IconButton(
                onClick = onNewTab,
                enabled = snapshot.canOpenNewTab,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "New tab (${BrowserTabManager.MAX_TABS} max)",
                    tint = if (snapshot.canOpenNewTab) BrowserColors.TextPrimary else BrowserColors.Border
                )
            }
        }
    }
}

@Composable
private fun AddressBar(
    tab: BrowserTabState,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onReloadOrStop: () -> Unit
) {
    Surface(color = BrowserColors.Card, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = BrowserColors.Background,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BrowserColors.Border),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (tab.isSecureHttps) Icons.Outlined.Lock else Icons.Outlined.Public,
                        contentDescription = if (tab.isSecureHttps) "HTTPS secure" else "Address",
                        tint = if (tab.isSecureHttps) BrowserColors.LiveSpeed else BrowserColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (tab.addressInput.isEmpty()) {
                            Text(
                                text = "Search or enter HTTPS address",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BrowserColors.TextSecondary
                            )
                        }
                        BasicTextField(
                            value = tab.addressInput,
                            onValueChange = onValueChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = BrowserColors.TextPrimary
                            ),
                            cursorBrush = SolidColor(BrowserColors.Primary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (tab.addressInput.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear address",
                            tint = BrowserColors.TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onClear() }
                        )
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            IconButton(
                onClick = onReloadOrStop,
                enabled = !tab.url.isNullOrBlank() || tab.isLoading,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = if (tab.isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                    contentDescription = if (tab.isLoading) "Stop loading" else "Reload",
                    tint = if (!tab.url.isNullOrBlank() || tab.isLoading) {
                        BrowserColors.TextPrimary
                    } else {
                        BrowserColors.Border
                    }
                )
            }
        }
    }
}

@Composable
private fun StartSurface(tabCountLabel: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = null,
            tint = BrowserColors.Primary,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Flux Browser Prototype",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = BrowserColors.TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "HTTPS-only 5-tab browser ($tabCountLabel open) wired directly to Flux Engine's OkHttp downloader. Tap any file link to forward session headers in memory.",
            style = MaterialTheme.typography.bodyMedium,
            color = BrowserColors.TextSecondary
        )
    }
}

@Composable
private fun BottomBrowserBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    hasActiveUrl: Boolean,
    activeTransferCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onSendCurrentUrl: () -> Unit,
    onOpenQueue: () -> Unit,
    onClearSession: () -> Unit
) {
    Surface(color = BrowserColors.Card, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, enabled = canGoBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = if (canGoBack) BrowserColors.TextPrimary else BrowserColors.Border
                )
            }
            IconButton(onClick = onForward, enabled = canGoForward) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = "Forward",
                    tint = if (canGoForward) BrowserColors.TextPrimary else BrowserColors.Border
                )
            }
            IconButton(onClick = onSendCurrentUrl, enabled = hasActiveUrl) {
                Icon(
                    imageVector = Icons.Outlined.FileDownload,
                    contentDescription = "Send current URL to Flux",
                    tint = if (hasActiveUrl) BrowserColors.LiveSpeed else BrowserColors.Border
                )
            }
            IconButton(onClick = onOpenQueue) {
                BadgedBox(
                    badge = {
                        if (activeTransferCount > 0) {
                            Badge(containerColor = BrowserColors.Primary) {
                                Text(activeTransferCount.toString())
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Open download queue",
                        tint = BrowserColors.TextPrimary
                    )
                }
            }
            IconButton(onClick = onClearSession) {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = "Clear session data",
                    tint = BrowserColors.TextSecondary
                )
            }
        }
    }
}
