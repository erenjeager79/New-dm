package dev.flux.engine.transport

import dev.flux.engine.resolve.FluxResolve
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Production OkHttp-backed [HttpTransport].
 * - Enables HTTP/2 and HTTP/1.1 with connection pooling.
 * - Manually handles redirects so sensitive headers (Authorization, Cookie) are never forwarded cross-origin.
 * - Forces `Accept-Encoding: identity` on range requests so byte offsets remain exact.
 * - Never disables TLS verification.
 */
class OkHttpTransport(
    maxConcurrentRequests: Int = 32,
    maxRequestsPerHost: Int = 16,
    connectTimeoutSeconds: Long = 15L,
    readTimeoutSeconds: Long = 30L,
    baseClient: OkHttpClient? = null
) : HttpTransport {

    override val name: String = "OkHttp"

    private val client: OkHttpClient

    init {
        val totalLimit = maxConcurrentRequests.coerceIn(4, 128)
        val perHostLimit = maxRequestsPerHost.coerceIn(2, 32)
        val dispatcher = Dispatcher().apply {
            maxRequests = totalLimit
            maxRequestsPerHost = perHostLimit
        }
        val builder = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(maxIdleConnections = 24, keepAliveDuration = 2, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)

        client = builder.build()
    }

    override suspend fun execute(request: HttpRequestSpec): HttpResponseStream {
        var currentUrl = request.url
        var activeHeaders = request.headers.toMutableMap()
        val redirectChain = mutableListOf(currentUrl)
        var redirectCount = 0

        while (true) {
            val parsedUrl = currentUrl.toHttpUrlOrNull()
                ?: throw IOException("Invalid URL scheme or syntax: ${FluxResolve.redactUrl(currentUrl)}")

            require(parsedUrl.scheme == "http" || parsedUrl.scheme == "https") {
                "Unsupported URL scheme: ${parsedUrl.scheme}"
            }

            val builder = Request.Builder().url(parsedUrl)
            if (request.tag != null) {
                builder.tag(String::class.java, request.tag)
            }

            activeHeaders.forEach { (k, v) -> builder.header(k, v) }

            if (request.range != null) {
                builder.header("Range", request.range.toHttpRangeHeader())
                builder.header("Accept-Encoding", "identity")
            } else if (request.requireIdentityEncoding) {
                builder.header("Accept-Encoding", "identity")
            }

            when (request.method) {
                HttpMethod.HEAD -> builder.head()
                HttpMethod.GET -> builder.get()
            }

            val response = executeSingle(builder.build())
            if (response.code in REDIRECT_CODES) {
                val location = response.header("Location")
                response.close()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect HTTP ${response.code} missing Location header")
                }
                if (redirectCount >= request.maxRedirects) {
                    throw IOException("Too many redirects (limit=${request.maxRedirects})")
                }
                val resolvedNext = parsedUrl.resolve(location)
                    ?: throw IOException("Malformed redirect target")

                if (resolvedNext.scheme != "http" && resolvedNext.scheme != "https") {
                    throw IOException("Blocked redirect to unsupported scheme: ${resolvedNext.scheme}")
                }

                // Never leak credentials across origins
                if (!sameOrigin(parsedUrl.host, parsedUrl.port, parsedUrl.scheme, resolvedNext.host, resolvedNext.port, resolvedNext.scheme)) {
                    activeHeaders = activeHeaders.filterKeys { key ->
                        !key.equals("Authorization", ignoreCase = true) &&
                            !key.equals("Cookie", ignoreCase = true) &&
                            !key.equals("Proxy-Authorization", ignoreCase = true)
                    }.toMutableMap()
                }

                currentUrl = resolvedNext.toString()
                redirectChain.add(currentUrl)
                redirectCount++
                continue
            }

            return OkHttpResponseStream(response, currentUrl, redirectChain.toList())
        }
    }

    private suspend fun executeSingle(okRequest: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(okRequest)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }

    override fun cancelByTag(tag: String) {
        client.dispatcher.queuedCalls().filter { it.request().tag(String::class.java) == tag }.forEach { it.cancel() }
        client.dispatcher.runningCalls().filter { it.request().tag(String::class.java) == tag }.forEach { it.cancel() }
    }

    override fun close() {
        client.dispatcher.cancelAll()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun sameOrigin(
        hostA: String,
        portA: Int,
        schemeA: String,
        hostB: String,
        portB: Int,
        schemeB: String
    ): Boolean = hostA.equals(hostB, ignoreCase = true) &&
        portA == portB &&
        schemeA.equals(schemeB, ignoreCase = true)

    private class OkHttpResponseStream(
        private val response: Response,
        override val finalUrl: String,
        override val redirectChain: List<String>
    ) : HttpResponseStream {
        override val statusCode: Int get() = response.code
        override val protocol: String? get() = response.protocol.toString()
        override val contentLength: Long?
            get() {
                val len = response.header("Content-Length")?.trim()?.toLongOrNull()
                return len?.takeIf { it >= 0L }
            }
        override val contentType: String? get() = response.header("Content-Type")
        override val contentRange: String? get() = response.header("Content-Range")
        override val contentEncoding: String? get() = response.header("Content-Encoding")
        override val contentDisposition: String? get() = response.header("Content-Disposition")
        override val acceptRanges: String? get() = response.header("Accept-Ranges")
        override val eTag: String? get() = response.header("ETag")
        override val lastModified: String? get() = response.header("Last-Modified")
        override val retryAfter: String? get() = response.header("Retry-After")
        override val bodyStream: InputStream? get() = response.body?.byteStream()

        override fun close() {
            response.close()
        }
    }

    private companion object {
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
