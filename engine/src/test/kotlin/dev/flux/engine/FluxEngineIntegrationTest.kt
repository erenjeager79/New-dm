package dev.flux.engine

import dev.flux.engine.controller.EngineConfig
import dev.flux.engine.controller.FluxController
import dev.flux.engine.model.AdaptiveMode
import dev.flux.engine.model.DownloadState
import dev.flux.engine.recovery.InMemoryDownloadRepository
import dev.flux.engine.resolve.FluxResolve
import dev.flux.engine.scheduler.FluxScheduler
import dev.flux.engine.transport.OkHttpTransport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class FluxEngineIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var transport: OkHttpTransport

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        transport = OkHttpTransport()
    }

    @After
    fun tearDown() {
        transport.close()
        server.shutdown()
    }

    @Test
    fun parallelRangedDownloadMatchesExpectedSha256() = runBlocking {
        val payload = ByteArray(1024 * 1024 + 317) { idx -> (idx * 31 + 7).toByte() }
        val expectedSha = sha256(payload)
        val eTag = "\"flux-test-v1\""

        server.dispatcher = rangeAwareDispatcher(payload, eTag)
        val publishedDir = tempFolder.newFolder("published")
        val controller = buildController(publishedDir)

        val task = controller.enqueue(
            rawUrl = server.url("/payload.bin").toString(),
            expectedSha256 = expectedSha,
            adaptiveMode = AdaptiveMode.W4
        )

        val finalState = awaitTerminal(controller, task.id)
        assertEquals(finalState.lastError, DownloadState.COMPLETED, finalState.state)
        assertEquals(payload.size.toLong(), finalState.verifiedBytes)
        assertArrayEquals(payload, File(publishedDir, finalState.fileName).readBytes())
    }

    @Test
    fun ignoredRangeReturningHttp200FallsBackSafely() = runBlocking {
        val payload = ByteArray(128 * 1024) { it.toByte() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Length", payload.size)
                    .setHeader("Content-Type", "application/octet-stream")
                    .setBody(Buffer().write(payload))
            }
        }
        val publishedDir = tempFolder.newFolder("published_fallback")
        val controller = buildController(publishedDir)

        val task = controller.enqueue(server.url("/full.bin").toString(), adaptiveMode = AdaptiveMode.W4)
        val finalState = awaitTerminal(controller, task.id)
        assertEquals(finalState.lastError, DownloadState.COMPLETED, finalState.state)
        assertArrayEquals(payload, File(publishedDir, finalState.fileName).readBytes())
    }

    @Test
    fun zeroByteFileCompletesCleanly() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(416)
                .setHeader("Content-Range", "bytes */0")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", "0")
        )
        val publishedDir = tempFolder.newFolder("published_zero")
        val controller = buildController(publishedDir)

        val task = controller.enqueue(server.url("/empty.txt").toString())
        val finalState = awaitTerminal(controller, task.id)
        assertEquals(DownloadState.COMPLETED, finalState.state)
        assertEquals(0L, finalState.verifiedBytes)
        assertEquals(0L, File(publishedDir, finalState.fileName).length())
    }

    @Test
    fun htmlErrorPageIsRejectedAsFailure() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html><body>Login Required</body></html>")
        )
        val publishedDir = tempFolder.newFolder("published_html")
        val controller = buildController(publishedDir)

        val task = controller.enqueue(server.url("/archive.zip").toString())
        val finalState = awaitTerminal(controller, task.id)
        assertEquals(DownloadState.FAILED, finalState.state)
        assertTrue(finalState.lastError?.contains("HTML", ignoreCase = true) == true)
    }

    @Test
    fun checksumMismatchFailsBeforePublication() = runBlocking {
        val payload = "integrity-check-bytes".repeat(500).toByteArray()
        server.dispatcher = rangeAwareDispatcher(payload, "\"v1\"")
        val publishedDir = tempFolder.newFolder("published_bad_sha")
        val controller = buildController(publishedDir)

        val task = controller.enqueue(
            rawUrl = server.url("/bad.bin").toString(),
            expectedSha256 = "0".repeat(64),
            adaptiveMode = AdaptiveMode.W2
        )
        val finalState = awaitTerminal(controller, task.id)
        assertEquals(DownloadState.FAILED, finalState.state)
        assertTrue(publishedDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun forwardedSessionHeadersReachProbeAndTransferRequests() = runBlocking {
        val payload = "cookie-gated-payload".repeat(200).toByteArray()
        val seenCookies = mutableListOf<String?>()
        val seenUserAgents = mutableListOf<String?>()
        val seenReferers = mutableListOf<String?>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seenCookies.add(request.getHeader("Cookie"))
                seenUserAgents.add(request.getHeader("User-Agent"))
                seenReferers.add(request.getHeader("Referer"))
                if (request.getHeader("Cookie") != "sid=flux-proto") {
                    return MockResponse().setResponseCode(403)
                }
                val rangeHeader = request.getHeader("Range")
                if (rangeHeader != null) {
                    val parsed = FluxResolve.parseContentRange(rangeHeader.replace("=", " ") + "/${payload.size}")
                    if (parsed != null && parsed.startInclusive < payload.size) {
                        val endExclusive = minOf(parsed.endExclusive, payload.size.toLong()).toInt()
                        val slice = payload.copyOfRange(parsed.startInclusive.toInt(), endExclusive)
                        return MockResponse()
                            .setResponseCode(206)
                            .setHeader("ETag", "\"cookie-v1\"")
                            .setHeader("Content-Range", "bytes ${parsed.startInclusive}-${endExclusive - 1}/${payload.size}")
                            .setHeader("Content-Length", slice.size)
                            .setBody(Buffer().write(slice))
                    }
                }
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Length", payload.size)
                    .setBody(Buffer().write(payload))
            }
        }

        val publishedDir = tempFolder.newFolder("published_headers")
        val controller = buildController(publishedDir)
        val task = controller.enqueue(
            rawUrl = server.url("/protected.bin").toString(),
            adaptiveMode = AdaptiveMode.W2,
            requestHeaders = mapOf(
                "Cookie" to "sid=flux-proto",
                "User-Agent" to "FluxBrowserProto/1.0",
                "Referer" to "https://origin.example.org/files"
            ),
            suggestedFileName = "custom-name.bin"
        )

        val finalState = awaitTerminal(controller, task.id)
        assertEquals(finalState.lastError, DownloadState.COMPLETED, finalState.state)
        assertArrayEquals(payload, File(publishedDir, finalState.fileName).readBytes())
        assertTrue(seenCookies.isNotEmpty() && seenCookies.all { it == "sid=flux-proto" })
        assertTrue(seenUserAgents.all { it == "FluxBrowserProto/1.0" })
        assertTrue(seenReferers.all { it == "https://origin.example.org/files" })
    }

    @Test
    fun crossOriginRedirectStripsForwardedCookieHeader() = runBlocking {
        val targetServer = MockWebServer()
        targetServer.start()
        try {
            val payload = "redirected-bytes".repeat(100).toByteArray()
            var targetCookie: String? = "UNSET"
            targetServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    targetCookie = request.getHeader("Cookie")
                    return MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Length", payload.size)
                        .setBody(Buffer().write(payload))
                }
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", targetServer.url("/cdn/file.bin").toString())
            )

            val publishedDir = tempFolder.newFolder("published_redirect_cookie")
            val controller = buildController(publishedDir)
            val task = controller.enqueue(
                rawUrl = server.url("/start.bin").toString(),
                adaptiveMode = AdaptiveMode.W1,
                requestHeaders = mapOf("Cookie" to "secret=do-not-leak")
            )

            val finalState = awaitTerminal(controller, task.id)
            assertEquals(finalState.lastError, DownloadState.COMPLETED, finalState.state)
            assertEquals(null, targetCookie)
        } finally {
            targetServer.shutdown()
        }
    }

    private fun buildController(publishedDir: File): FluxController {
        val resolve = FluxResolve(transport)
        val scheduler = FluxScheduler(transport)
        val controller = FluxController(
            tempDirectory = tempFolder.newFolder(),
            transport = transport,
            resolve = resolve,
            scheduler = scheduler,
            repository = InMemoryDownloadRepository(),
            publisher = { task, tempFile ->
                val dest = File(publishedDir, task.fileName)
                tempFile.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        )
        controller.updateConfig(EngineConfig(autoRetry = false))
        return controller
    }

    private suspend fun awaitTerminal(controller: FluxController, taskId: String) =
        withTimeout(15_000L) {
            controller.observe(taskId).first { it != null && it.state.isTerminal }!!
        }

    private fun rangeAwareDispatcher(payload: ByteArray, eTag: String) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val rangeHeader = request.getHeader("Range")
            if (rangeHeader == null) {
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("ETag", eTag)
                    .setHeader("Content-Length", payload.size)
                    .setBody(Buffer().write(payload))
            }
            val parsed = FluxResolve.parseContentRange(rangeHeader.replace("=", " ") + "/${payload.size}")
            if (parsed == null || parsed.startInclusive >= payload.size) {
                return MockResponse()
                    .setResponseCode(416)
                    .setHeader("Content-Range", "bytes */${payload.size}")
            }
            val endExclusive = minOf(parsed.endExclusive, payload.size.toLong()).toInt()
            val slice = payload.copyOfRange(parsed.startInclusive.toInt(), endExclusive)
            return MockResponse()
                .setResponseCode(206)
                .setHeader("ETag", eTag)
                .setHeader("Content-Range", "bytes ${parsed.startInclusive}-${endExclusive - 1}/${payload.size}")
                .setHeader("Content-Length", slice.size)
                .setBody(Buffer().write(slice))
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
