package dev.flux.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.flux.browser.core.BrowserUrlHelper
import dev.flux.browser.core.NavigationDecision

/**
 * Callbacks bridging hardened WebView events into [BrowserViewModel].
 */
interface TabWebViewCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onHistoryUpdated(tabId: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleChanged(tabId: String, title: String?)
    fun onNavigationBlocked(reason: String)
    fun onDownloadIntercepted(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        referer: String?,
        cookieHeader: String?
    )
}

/**
 * Constructs hardened, sandboxed WebView instances for the 5-tab prototype:
 * - JavaScript enabled with DOM storage for modern web apps.
 * - Zero file:// or content:// access and zero @JavascriptInterface bridges.
 * - Mixed content disabled, Safe Browsing enabled, third-party cookies blocked.
 * - SSL errors always cancelled; non-HTTPS and unsupported schemes blocked.
 */
object HardenedWebViewFactory {

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    fun create(
        context: Context,
        tabId: String,
        callbacks: TabWebViewCallbacks
    ): WebView {
        val webView = WebView(context)
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, false)

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val targetUrl = request?.url?.toString() ?: return true
                return when (val decision = BrowserUrlHelper.validateNavigationUrl(targetUrl)) {
                    is NavigationDecision.AllowHttps -> false
                    is NavigationDecision.Block -> {
                        if (request.isForMainFrame) {
                            callbacks.onNavigationBlocked(decision.reason)
                        }
                        true
                    }
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank()) {
                    callbacks.onPageStarted(tabId, url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    callbacks.onPageFinished(
                        tabId = tabId,
                        url = url,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                callbacks.onHistoryUpdated(
                    tabId = tabId,
                    canGoBack = view?.canGoBack() == true,
                    canGoForward = view?.canGoForward() == true
                )
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                // Never proceed past invalid TLS certificates.
                handler?.cancel()
                callbacks.onNavigationBlocked("Blocked connection due to an untrusted TLS/SSL certificate.")
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Page failed to load."
                    callbacks.onNavigationBlocked(desc)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgressChanged(tabId, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                callbacks.onTitleChanged(tabId, title)
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            val currentPageUrl = webView.url
            val cookieHeader = runCatching { cookieManager.getCookie(url) }.getOrNull()
            callbacks.onDownloadIntercepted(
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                contentLength = contentLength,
                referer = currentPageUrl,
                cookieHeader = cookieHeader
            )
        }

        return webView
    }
}
