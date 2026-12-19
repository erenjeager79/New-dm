package dev.flux.engine.resolve

import dev.flux.engine.model.ByteRange
import dev.flux.engine.model.ResolvedResource
import dev.flux.engine.model.ResourceValidators
import dev.flux.engine.transport.HttpMethod
import dev.flux.engine.transport.HttpRequestSpec
import dev.flux.engine.transport.HttpTransport
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ParsedContentRange(
    val startInclusive: Long,
    val endInclusive: Long,
    val totalLength: Long?
) {
    val endExclusive: Long get() = endInclusive + 1L
    val expectedLength: Long get() = endExclusive - startInclusive
}

/**
 * URL, metadata, range-capability, filename, and redaction resolver (Section 06).
 * Never trusts `Accept-Ranges: bytes` without validating an actual HTTP 206 `Content-Range` response.
 */
class FluxResolve(
    private val transport: HttpTransport,
    private val clockNanos: () -> Long = System::nanoTime
) {

    suspend fun resolve(
        rawUrl: String,
        headers: Map<String, String> = emptyMap(),
        existingFileNames: Set<String> = emptySet(),
        tag: String? = null
    ): ResolvedResource {
        val normalizedUrl = validateUrl(rawUrl)
        val startedNs = clockNanos()

        // Prefer a single GET with Range: bytes=0-0 to verify real 206 + Content-Range + total length in 1 RTT.
        val probeRequest = HttpRequestSpec(
            url = normalizedUrl,
            method = HttpMethod.GET,
            headers = headers,
            range = ByteRange(0L, 1L),
            requireIdentityEncoding = true,
            tag = tag
        )

        return transport.execute(probeRequest).use { response ->
            val durationMs = ((clockNanos() - startedNs) / 1_000_000L).coerceAtLeast(0L)
            val status = response.statusCode
            val contentType = response.contentType
            val isHtml = isLikelyHtmlPage(contentType, response.contentDisposition, response.finalUrl)

            when (status) {
                206 -> {
                    val parsedRange = parseContentRange(response.contentRange)
                        ?: throw IOException("Server returned HTTP 206 with invalid Content-Range: ${response.contentRange}")
                    if (parsedRange.startInclusive != 0L || parsedRange.endInclusive != 0L) {
                        throw IOException("Probe expected bytes 0-0 but received ${response.contentRange}")
                    }
                    val total = parsedRange.totalLength
                    val fileName = resolveConflict(
                        sanitizeFileName(
                            extractFileName(response.contentDisposition, response.finalUrl, contentType)
                        ),
                        existingFileNames
                    )
                    ResolvedResource(
                        originalUrl = normalizedUrl,
                        finalUrl = response.finalUrl,
                        fileName = fileName,
                        mimeType = contentType?.substringBefore(';')?.trim(),
                        contentLength = total,
                        supportsRanges = total != null && total > 0L,
                        validators = ResourceValidators(
                            eTag = response.eTag,
                            lastModified = response.lastModified,
                            contentLength = total
                        ),
                        negotiatedProtocol = response.protocol,
                        resolveDurationMs = durationMs,
                        isHtmlPage = isHtml
                    )
                }

                200 -> {
                    val total = if (response.contentEncoding.isNullOrBlank() ||
                        response.contentEncoding.equals("identity", ignoreCase = true)
                    ) {
                        response.contentLength
                    } else {
                        null
                    }
                    val fileName = resolveConflict(
                        sanitizeFileName(
                            extractFileName(response.contentDisposition, response.finalUrl, contentType)
                        ),
                        existingFileNames
                    )
                    ResolvedResource(
                        originalUrl = normalizedUrl,
                        finalUrl = response.finalUrl,
                        fileName = fileName,
                        mimeType = contentType?.substringBefore(';')?.trim(),
                        contentLength = total,
                        supportsRanges = false,
                        validators = ResourceValidators(
                            eTag = response.eTag,
                            lastModified = response.lastModified,
                            contentLength = total
                        ),
                        negotiatedProtocol = response.protocol,
                        resolveDurationMs = durationMs,
                        isHtmlPage = isHtml
                    )
                }

                416 -> {
                    // Zero-byte files commonly return 416 with `Content-Range: bytes */0`.
                    val total = parseUnsatisfiedTotalLength(response.contentRange)
                    if (total == 0L) {
                        val fileName = resolveConflict(
                            sanitizeFileName(
                                extractFileName(response.contentDisposition, response.finalUrl, contentType)
                            ),
                            existingFileNames
                        )
                        ResolvedResource(
                            originalUrl = normalizedUrl,
                            finalUrl = response.finalUrl,
                            fileName = fileName,
                            mimeType = contentType?.substringBefore(';')?.trim(),
                            contentLength = 0L,
                            supportsRanges = false,
                            validators = ResourceValidators(
                                eTag = response.eTag,
                                lastModified = response.lastModified,
                                contentLength = 0L
                            ),
                            negotiatedProtocol = response.protocol,
                            resolveDurationMs = durationMs,
                            isHtmlPage = false
                        )
                    } else {
                        throw IOException("Range probe rejected with HTTP 416 (${response.contentRange})")
                    }
                }

                else -> {
                    throw HttpStatusException(status, parseRetryAfterMs(response.retryAfter), isHtml)
                }
            }
        }
    }

    class HttpStatusException(
        val statusCode: Int,
        val retryAfterMs: Long?,
        val isHtml: Boolean
    ) : IOException("Unexpected HTTP status $statusCode")

    companion object {
        private val CONTENT_RANGE_REGEX = Regex("""^\s*bytes\s+(\d+)-(\d+)/(\d+|\*)\s*$""", RegexOption.IGNORE_CASE)
        private val UNSATISFIED_RANGE_REGEX = Regex("""^\s*bytes\s+\*/(\d+)\s*$""", RegexOption.IGNORE_CASE)
        private val FILENAME_STAR_REGEX = Regex("""filename\*\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
        private val FILENAME_REGEX = Regex("""filename\s*=\s*(?:"([^"]*)"|([^;\s]+))""", RegexOption.IGNORE_CASE)
        private val SENSITIVE_QUERY_KEYS = setOf(
            "token", "access_token", "auth", "signature", "sig", "x-amz-signature",
            "x-amz-credential", "x-amz-security-token", "policy", "key", "apikey",
            "api_key", "expires", "se", "sp", "sv", "sr", "st"
        )

        fun validateUrl(raw: String): String {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "URL cannot be empty" }
            val uri = try {
                URI(trimmed)
            } catch (e: Exception) {
                throw IllegalArgumentException("Malformed URL: ${e.message}")
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
                ?: throw IllegalArgumentException("URL must include http:// or https://")
            require(scheme == "http" || scheme == "https") {
                "Only HTTP and HTTPS downloads are supported (got $scheme)"
            }
            require(!uri.host.isNullOrBlank()) { "URL must include a valid hostname" }
            return trimmed
        }

        fun parseContentRange(header: String?): ParsedContentRange? {
            if (header.isNullOrBlank()) return null
            val match = CONTENT_RANGE_REGEX.matchEntire(header) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            if (start < 0L || end < start) return null
            val totalGroup = match.groupValues[3]
            val total = if (totalGroup == "*") null else totalGroup.toLongOrNull()
            if (total != null && total <= end) return null
            return ParsedContentRange(start, end, total)
        }

        fun parseUnsatisfiedTotalLength(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val match = UNSATISFIED_RANGE_REGEX.matchEntire(header) ?: return null
            return match.groupValues[1].toLongOrNull()
        }

        fun parseRetryAfterMs(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val seconds = header.trim().toLongOrNull()
            if (seconds != null && seconds >= 0L) {
                return seconds * 1000L
            }
            return null
        }

        fun isLikelyHtmlPage(contentType: String?, contentDisposition: String?, url: String): Boolean {
            if (!contentDisposition.isNullOrBlank() &&
                contentDisposition.contains("attachment", ignoreCase = true)
            ) {
                return false
            }
            val cleanType = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return false
            if (cleanType != "text/html" && cleanType != "application/xhtml+xml") {
                return false
            }
            val path = runCatching { URI(url).path.lowercase(Locale.ROOT) }.getOrDefault("")
            return !path.endsWith(".html") && !path.endsWith(".htm")
        }

        fun extractFileName(
            contentDisposition: String?,
            url: String,
            contentType: String?
        ): String {
            if (!contentDisposition.isNullOrBlank()) {
                val starMatch = FILENAME_STAR_REGEX.find(contentDisposition)
                if (starMatch != null) {
                    val raw = starMatch.groupValues[1].trim().trim('"')
                    val decoded = if (raw.contains("''")) {
                        val valuePart = raw.substringAfter("''")
                        runCatching { URLDecoder.decode(valuePart, StandardCharsets.UTF_8.name()) }.getOrDefault(valuePart)
                    } else {
                        raw
                    }
                    if (decoded.isNotBlank()) return decoded
                }

                val plainMatch = FILENAME_REGEX.find(contentDisposition)
                if (plainMatch != null) {
                    val raw = plainMatch.groupValues[1].ifBlank { plainMatch.groupValues[2] }.trim()
                    if (raw.isNotBlank()) return raw
                }
            }

            val pathName = runCatching {
                val path = URI(url).rawPath ?: ""
                val segment = path.substringAfterLast('/')
                if (segment.isNotBlank()) URLDecoder.decode(segment, StandardCharsets.UTF_8.name()) else ""
            }.getOrDefault("")

            if (pathName.isNotBlank()) return pathName

            val ext = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.let {
                when (it) {
                    "application/pdf" -> ".pdf"
                    "application/zip" -> ".zip"
                    "application/vnd.android.package-archive" -> ".apk"
                    "image/jpeg" -> ".jpg"
                    "image/png" -> ".png"
                    "video/mp4" -> ".mp4"
                    "text/plain" -> ".txt"
                    else -> ".bin"
                }
            } ?: ".bin"
            return "download$ext"
        }

        fun sanitizeFileName(raw: String): String {
            val base = raw
                .replace('\\', '/')
                .substringAfterLast('/')
                .replace(Regex("""[<>:"/\\|?*\u0000-\u001F]"""), "_")
                .trim()
                .trimStart('.')
            val safe = if (base.isBlank() || base == "." || base == "..") "download.bin" else base
            return if (safe.length > 180) {
                val dot = safe.lastIndexOf('.')
                if (dot in 1 until safe.length - 1) {
                    val ext = safe.substring(dot)
                    safe.substring(0, (180 - ext.length).coerceAtLeast(1)) + ext
                } else {
                    safe.substring(0, 180)
                }
            } else {
                safe
            }
        }

        fun resolveConflict(fileName: String, existing: Set<String>): String {
            if (fileName !in existing) return fileName
            val dot = fileName.lastIndexOf('.')
            val hasExt = dot in 1 until fileName.length - 1
            val stem = if (hasExt) fileName.substring(0, dot) else fileName
            val ext = if (hasExt) fileName.substring(dot) else ""
            var index = 1
            while (true) {
                val candidate = "$stem ($index)$ext"
                if (candidate !in existing) return candidate
                index++
            }
        }

        /**
         * Strips sensitive query parameters and userinfo before writing URLs to logs, profiles, or exports.
         */
        fun redactUrl(rawUrl: String): String {
            val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return "[invalid-url]"
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: "[unknown-host]"
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val path = uri.rawPath ?: ""
            val rawQuery = uri.rawQuery
            if (rawQuery.isNullOrBlank()) {
                return "$scheme://$host$portPart$path"
            }
            val redactedQuery = rawQuery.split('&').joinToString("&") { part ->
                val eq = part.indexOf('=')
                if (eq == -1) {
                    part
                } else {
                    val key = part.substring(0, eq)
                    if (key.lowercase(Locale.ROOT) in SENSITIVE_QUERY_KEYS) {
                        "$key=[REDACTED]"
                    } else {
                        "$key=[...]"
                    }
                }
            }
            return "$scheme://$host$portPart$path?$redactedQuery"
        }
    }
}
