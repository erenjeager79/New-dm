package dev.flux.browser.core

import dev.flux.engine.resolve.FluxResolve
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

sealed class NavigationDecision {
    data class AllowHttps(val url: String) : NavigationDecision()
    data class Block(val reason: String) : NavigationDecision()
}

/**
 * Pure-Kotlin URL normalization, HTTPS-only enforcement, and safe header builder.
 * Zero Android dependencies so every edge case is unit-testable on the JVM.
 */
object BrowserUrlHelper {
    private const val SEARCH_BASE_URL = "https://duckduckgo.com/?q="
    private val SCHEME_PREFIX_REGEX = Regex("""^([a-zA-Z][a-zA-Z0-9+.\-]*):""")
    private val HOST_LIKE_REGEX = Regex("""^[a-zA-Z0-9.\-]+(?::\d{1,5})?(?:[/?#].*)?$""")

    /**
     * Converts user address-bar input into a safe HTTPS navigation or a clear blocked reason.
     */
    fun normalizeInput(rawInput: String): NavigationDecision {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return NavigationDecision.Block("Enter an HTTPS address or search query.")
        }

        val schemeMatch = SCHEME_PREFIX_REGEX.find(trimmed)
        if (schemeMatch != null) {
            val isExplicitPort = schemeMatch.range.last < trimmed.lastIndex &&
                trimmed.getOrNull(schemeMatch.range.last + 1)?.isDigit() == true &&
                !trimmed.contains("://") &&
                HOST_LIKE_REGEX.matches(trimmed)

            if (!isExplicitPort) {
                return validateNavigationUrl(trimmed)
            }
        }

        val looksLikeHost = !trimmed.any { it.isWhitespace() } &&
            trimmed.contains('.') &&
            HOST_LIKE_REGEX.matches(trimmed)

        if (looksLikeHost) {
            return validateNavigationUrl("https://$trimmed")
        }

        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return NavigationDecision.AllowHttps("$SEARCH_BASE_URL$encoded")
    }

    /**
     * Validates a target navigation URL (used by WebViewClient.shouldOverrideUrlLoading).
     * Strictly permits https:// only.
     */
    fun validateNavigationUrl(rawUrl: String): NavigationDecision {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return NavigationDecision.Block("Blocked empty navigation target.")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return NavigationDecision.Block("Malformed URL blocked.")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return NavigationDecision.Block("Blocked URL without an https:// scheme.")

        return when (scheme) {
            "https" -> {
                if (uri.host.isNullOrBlank()) {
                    NavigationDecision.Block("Blocked HTTPS URL with missing hostname.")
                } else {
                    NavigationDecision.AllowHttps(trimmed)
                }
            }

            "http" -> NavigationDecision.Block(
                "Blocked non-HTTPS (http://) link. Prototype enforces HTTPS-only browsing."
            )

            else -> NavigationDecision.Block(
                "Blocked unsupported scheme ($scheme:)."
            )
        }
    }

    /**
     * Builds sanitized HTTP headers for handoff to FluxController / OkHttpTransport.
     * Drops blanks and rejects CR/LF/null injection characters.
     */
    fun buildForwardedHeaders(
        cookie: String?,
        userAgent: String?,
        referer: String?
    ): Map<String, String> {
        val headers = LinkedHashMap<String, String>(3)
        sanitizeHeaderValue(cookie)?.let { headers["Cookie"] = it }
        sanitizeHeaderValue(userAgent)?.let { headers["User-Agent"] = it }
        sanitizeHeaderValue(referer)?.let { value ->
            val refUri = runCatching { URI(value) }.getOrNull()
            if (refUri != null && refUri.scheme?.lowercase(Locale.ROOT) == "https" && !refUri.host.isNullOrBlank()) {
                headers["Referer"] = value
            }
        }
        return headers
    }

    fun sanitizeHeaderValue(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        return trimmed
    }

    /**
     * Returns host (and non-default port) without query tokens or userinfo for UI display.
     */
    fun safeDisplayHost(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return "invalid-url"
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return "unknown-host"
        return if (uri.port != -1 && uri.port != 443) "$host:${uri.port}" else host
    }

    fun redactForLog(rawUrl: String): String = FluxResolve.redactUrl(rawUrl)
}

/**
 * Captured browser download metadata awaiting user confirmation before handoff to OkHttp.
 * Cookie values are intentionally omitted from [hasCookies] display text so raw secrets never render in UI.
 */
data class BrowserDownloadRequest(
    val url: String,
    val suggestedFileName: String,
    val mimeType: String?,
    val contentLength: Long?,
    val userAgent: String?,
    val referer: String?,
    val cookieHeader: String?
) {
    val displayHost: String get() = BrowserUrlHelper.safeDisplayHost(url)
    val hasCookies: Boolean get() = !cookieHeader.isNullOrBlank()
    val hasReferer: Boolean get() = !referer.isNullOrBlank()
    val hasUserAgent: Boolean get() = !userAgent.isNullOrBlank()

    fun toForwardedHeaders(): Map<String, String> =
        BrowserUrlHelper.buildForwardedHeaders(
            cookie = cookieHeader,
            userAgent = userAgent,
            referer = referer
        )

    fun redactedDisplayUrl(): String = BrowserUrlHelper.redactForLog(url)
}
