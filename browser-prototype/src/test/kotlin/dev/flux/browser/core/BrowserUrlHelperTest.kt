package dev.flux.browser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlHelperTest {

    @Test
    fun upgradesBareHostToHttpsAndRoutesPlainSearch() {
        val host = BrowserUrlHelper.normalizeInput("example.org/files")
        assertTrue(host is NavigationDecision.AllowHttps)
        assertEquals("https://example.org/files", (host as NavigationDecision.AllowHttps).url)

        val search = BrowserUrlHelper.normalizeInput("okhttp range downloads")
        assertTrue(search is NavigationDecision.AllowHttps)
        assertEquals(
            "https://duckduckgo.com/?q=okhttp+range+downloads",
            (search as NavigationDecision.AllowHttps).url
        )
    }

    @Test
    fun blocksHttpAndUnsafeSchemes() {
        assertTrue(BrowserUrlHelper.normalizeInput("http://example.com") is NavigationDecision.Block)
        assertTrue(BrowserUrlHelper.validateNavigationUrl("javascript:alert(1)") is NavigationDecision.Block)
        assertTrue(BrowserUrlHelper.validateNavigationUrl("file:///etc/passwd") is NavigationDecision.Block)
        assertTrue(BrowserUrlHelper.validateNavigationUrl("content://media/external/file/1") is NavigationDecision.Block)
        assertTrue(BrowserUrlHelper.validateNavigationUrl("intent://scan/#Intent;end") is NavigationDecision.Block)
        assertTrue(BrowserUrlHelper.validateNavigationUrl("data:text/html,<script>") is NavigationDecision.Block)
    }

    @Test
    fun sanitizesForwardedHeadersAndDropsCrlfOrHttpReferer() {
        val headers = BrowserUrlHelper.buildForwardedHeaders(
            cookie = "session=abc123",
            userAgent = "FluxBrowserProto/1.0\r\nX-Injected: bad",
            referer = "http://insecure.example.com/page"
        )

        assertEquals("session=abc123", headers["Cookie"])
        assertFalse(headers.containsKey("User-Agent"))
        assertFalse(headers.containsKey("Referer"))

        val validReferer = BrowserUrlHelper.buildForwardedHeaders(
            cookie = "sid=xyz",
            userAgent = "FluxBrowserProto/1.0",
            referer = "https://files.example.org/list"
        )
        assertEquals("https://files.example.org/list", validReferer["Referer"])
    }

    @Test
    fun redactsQueryTokensAndExtractsDisplayHost() {
        val req = BrowserDownloadRequest(
            url = "https://cdn.example.org/archive.zip?token=secret123&expires=999",
            suggestedFileName = "archive.zip",
            mimeType = "application/zip",
            contentLength = 1024L,
            userAgent = "FluxBrowserProto/1.0",
            referer = "https://example.org",
            cookieHeader = "session=super-secret"
        )
        assertEquals("cdn.example.org", req.displayHost)
        assertTrue(req.hasCookies)
        assertFalse(req.redactedDisplayUrl().contains("secret123"))
        assertTrue(req.redactedDisplayUrl().contains("token=[REDACTED]"))
    }
}
