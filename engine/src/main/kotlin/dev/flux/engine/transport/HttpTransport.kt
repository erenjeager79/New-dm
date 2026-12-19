package dev.flux.engine.transport

import dev.flux.engine.model.ByteRange
import java.io.Closeable
import java.io.InputStream

enum class HttpMethod {
    HEAD,
    GET
}

data class HttpRequestSpec(
    val url: String,
    val method: HttpMethod = HttpMethod.GET,
    val headers: Map<String, String> = emptyMap(),
    val range: ByteRange? = null,
    val requireIdentityEncoding: Boolean = false,
    val maxRedirects: Int = 8,
    val tag: String? = null
)

/**
 * Streaming HTTP response. Callers MUST close every instance inside a `use {}` block.
 */
interface HttpResponseStream : Closeable {
    val statusCode: Int
    val finalUrl: String
    val protocol: String?
    val contentLength: Long?
    val contentType: String?
    val contentRange: String?
    val contentEncoding: String?
    val contentDisposition: String?
    val acceptRanges: String?
    val eTag: String?
    val lastModified: String?
    val retryAfter: String?
    val redirectChain: List<String>
    val bodyStream: InputStream?
}

/**
 * Common transport abstraction (Section 07).
 * OkHttp is implemented first; Cronet can implement this interface later without changing scheduler or storage.
 */
interface HttpTransport : Closeable {
    val name: String
    suspend fun execute(request: HttpRequestSpec): HttpResponseStream
    fun cancelByTag(tag: String)
}
