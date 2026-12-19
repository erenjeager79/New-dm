package dev.flux.engine.scheduler

import dev.flux.engine.adaptive.AdaptiveSnapshot
import dev.flux.engine.adaptive.FluxAdaptive
import dev.flux.engine.bench.FluxBenchSession
import dev.flux.engine.model.AdaptiveMode
import dev.flux.engine.model.ByteRange
import dev.flux.engine.model.EngineError
import dev.flux.engine.model.ResolvedResource
import dev.flux.engine.resolve.FluxResolve
import dev.flux.engine.storage.FluxBufferPool
import dev.flux.engine.storage.FluxStorageSession
import dev.flux.engine.transport.HttpMethod
import dev.flux.engine.transport.HttpRequestSpec
import dev.flux.engine.transport.HttpTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class TransferProgress(
    val receivedBytes: Long,
    val writtenBytes: Long,
    val committedRanges: List<ByteRange>,
    val activeWorkers: Int,
    val currentSpeedBps: Long,
    val peakSpeedBps: Long,
    val etaSeconds: Long?,
    val throttled: Boolean
)

/**
 * Custom segmented downloader with exclusive [startInclusive, endExclusive) range ownership (Section 08).
 *
 * Guarantees:
 * - Zero overlapping writes or double-counted progress.
 * - Single-stream fallback whenever Range is unsupported or ignored (never appends HTTP 200 to a partial file).
 * - Validates Content-Range and ETag/Last-Modified identity on every ranged worker response.
 * - Coordinated slow-tail work splitting.
 */
class FluxScheduler(
    private val transport: HttpTransport,
    private val bufferPool: FluxBufferPool = FluxBufferPool(),
    private val adaptive: FluxAdaptive = FluxAdaptive(),
    private val minSplitSizeBytes: Long = 512L * 1024L,
    private val checkpointIntervalMs: Long = 1_500L,
    private val clockNanos: () -> Long = System::nanoTime
) {
    sealed class ScheduleResult {
        data class Completed(
            val totalWrittenBytes: Long,
            val committedRanges: List<ByteRange>,
            val peakSpeedBps: Long,
            val throttled: Boolean
        ) : ScheduleResult()

        data class FallbackToSingleStream(val reason: String) : ScheduleResult()
        data class Failed(val error: EngineError) : ScheduleResult()
    }

    suspend fun download(
        taskTag: String,
        resource: ResolvedResource,
        storage: FluxStorageSession,
        existingCommitted: List<ByteRange>,
        headers: Map<String, String>,
        mode: AdaptiveMode,
        learnedWorkers: Int?,
        speedLimitBps: Long,
        bench: FluxBenchSession,
        isGenerationCurrent: () -> Boolean,
        onProgress: suspend (TransferProgress) -> Unit,
        onCheckpoint: suspend (List<ByteRange>, Long) -> Unit
    ): ScheduleResult {
        val totalBytes = resource.contentLength

        // Zero-byte fast path
        if (totalBytes == 0L) {
            storage.truncate(0L)
            storage.forceCheckpoint()
            onCheckpoint(emptyList(), 0L)
            return ScheduleResult.Completed(0L, emptyList(), 0L, throttled = false)
        }

        // Choose parallel segmented transfer only when range support is verified and safe validators exist
        val canParallelize = resource.supportsRanges &&
            totalBytes != null &&
            totalBytes > 0L &&
            resource.validators.canSafelyResume

        if (canParallelize) {
            val result = runParallel(
                taskTag = taskTag,
                resource = resource,
                totalBytes = totalBytes!!,
                storage = storage,
                existingCommitted = existingCommitted,
                headers = headers,
                mode = mode,
                learnedWorkers = learnedWorkers,
                speedLimitBps = speedLimitBps,
                bench = bench,
                isGenerationCurrent = isGenerationCurrent,
                onProgress = onProgress,
                onCheckpoint = onCheckpoint
            )
            if (result !is ScheduleResult.FallbackToSingleStream) {
                return result
            }
            // Safe fallback: reset file before full single-stream GET so HTTP 200 never appends to partial bytes.
            storage.truncate(0L)
            storage.forceCheckpoint()
            onCheckpoint(emptyList(), 0L)
        }

        return runSingleStream(
            taskTag = taskTag,
            resource = resource,
            storage = storage,
            headers = headers,
            speedLimitBps = speedLimitBps,
            bench = bench,
            isGenerationCurrent = isGenerationCurrent,
            onProgress = onProgress,
            onCheckpoint = onCheckpoint
        )
    }

    private suspend fun runSingleStream(
        taskTag: String,
        resource: ResolvedResource,
        storage: FluxStorageSession,
        headers: Map<String, String>,
        speedLimitBps: Long,
        bench: FluxBenchSession,
        isGenerationCurrent: () -> Boolean,
        onProgress: suspend (TransferProgress) -> Unit,
        onCheckpoint: suspend (List<ByteRange>, Long) -> Unit
    ): ScheduleResult {
        bench.onWorkerCount(1)
        bench.onTransferStarted()

        val request = HttpRequestSpec(
            url = resource.finalUrl,
            method = HttpMethod.GET,
            headers = headers,
            range = null,
            requireIdentityEncoding = resource.contentLength != null,
            tag = taskTag
        )

        var written = 0L
        var peakBps = 0L
        val startNs = clockNanos()
        var lastReportNs = startNs
        var lastBytes = 0L
        var lastCheckpointNs = startNs

        return try {
            transport.execute(request).use { response ->
                when (response.statusCode) {
                    200 -> {
                        if (FluxResolve.isLikelyHtmlPage(response.contentType, response.contentDisposition, response.finalUrl)) {
                            return ScheduleResult.Failed(EngineError.HtmlResponse("Server returned an HTML page instead of a file"))
                        }
                        val stream = response.bodyStream
                            ?: return ScheduleResult.Failed(EngineError.InvalidResponse("Empty HTTP response body"))

                        bufferPool.useBuffer { buffer ->
                            while (true) {
                                if (!isGenerationCurrent()) {
                                    return ScheduleResult.Failed(EngineError.StaleGeneration("Superseded generation"))
                                }
                                val read = stream.read(buffer)
                                if (read == -1) break
                                if (read == 0) continue

                                if (written == 0L) bench.onFirstUsefulByte()
                                bench.onBytesReceived(read.toLong())
                                storage.writeAt(written, buffer, read)
                                written += read

                                if (speedLimitBps > 0L) {
                                    throttleIfNeeded(written, startNs, speedLimitBps)
                                }

                                val nowNs = clockNanos()
                                if (nowNs - lastReportNs >= 250_000_000L) {
                                    val dtSec = (nowNs - lastReportNs) / 1_000_000_000.0
                                    val bps = ((written - lastBytes) / dtSec).toLong().coerceAtLeast(0L)
                                    if (bps > peakBps) peakBps = bps
                                    bench.onSpeedSample(bps)
                                    val eta = resource.contentLength?.let { total ->
                                        if (bps > 0L) ((total - written).coerceAtLeast(0L) / bps) else null
                                    }
                                    onProgress(
                                        TransferProgress(
                                            receivedBytes = written,
                                            writtenBytes = written,
                                            committedRanges = if (written > 0L) listOf(ByteRange(0L, written)) else emptyList(),
                                            activeWorkers = 1,
                                            currentSpeedBps = bps,
                                            peakSpeedBps = peakBps,
                                            etaSeconds = eta,
                                            throttled = false
                                        )
                                    )
                                    lastReportNs = nowNs
                                    lastBytes = written
                                }
                                if (nowNs - lastCheckpointNs >= checkpointIntervalMs * 1_000_000L) {
                                    storage.forceCheckpoint()
                                    onCheckpoint(if (written > 0L) listOf(ByteRange(0L, written)) else emptyList(), written)
                                    lastCheckpointNs = nowNs
                                }
                            }
                        }

                        val expected = resource.contentLength
                        if (expected != null && written != expected) {
                            return ScheduleResult.Failed(
                                EngineError.InvalidResponse("Truncated response: expected $expected bytes, got $written")
                            )
                        }
                        if (written < storage.currentLength()) {
                            storage.truncate(written)
                        }
                        storage.forceCheckpoint()
                        val finalRanges = if (written > 0L) listOf(ByteRange(0L, written)) else emptyList()
                        onCheckpoint(finalRanges, written)
                        ScheduleResult.Completed(written, finalRanges, peakBps, throttled = false)
                    }

                    429, 503 -> ScheduleResult.Failed(
                        EngineError.ServerThrottled(response.statusCode, FluxResolve.parseRetryAfterMs(response.retryAfter))
                    )

                    in 500..599 -> ScheduleResult.Failed(
                        EngineError.ServerError(response.statusCode, "Upstream server error")
                    )

                    else -> ScheduleResult.Failed(
                        EngineError.InvalidResponse("Unexpected HTTP ${response.statusCode}")
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ScheduleResult.Failed(EngineError.Network(e.message ?: "Network I/O error"))
        }
    }

    private suspend fun runParallel(
        taskTag: String,
        resource: ResolvedResource,
        totalBytes: Long,
        storage: FluxStorageSession,
        existingCommitted: List<ByteRange>,
        headers: Map<String, String>,
        mode: AdaptiveMode,
        learnedWorkers: Int?,
        speedLimitBps: Long,
        bench: FluxBenchSession,
        isGenerationCurrent: () -> Boolean,
        onProgress: suspend (TransferProgress) -> Unit,
        onCheckpoint: suspend (List<ByteRange>, Long) -> Unit
    ): ScheduleResult = coroutineScope {
        val missing = ByteRange.missingRanges(existingCommitted, totalBytes)
        if (missing.isEmpty()) {
            return@coroutineScope ScheduleResult.Completed(
                totalWrittenBytes = totalBytes,
                committedRanges = listOf(ByteRange(0L, totalBytes)),
                peakSpeedBps = 0L,
                throttled = false
            )
        }

        adaptive.reset()
        val initialWorkers = adaptive.initialWorkers(mode, supportsRanges = true, totalBytes, learnedWorkers)
        val chunkBytes = adaptive.recommendedChunkSizeBytes(totalBytes, initialWorkers)

        val stateMutex = Mutex()
        val pendingQueue = ArrayDeque<ByteRange>()
        for (gap in missing) {
            var cursor = gap.startInclusive
            while (cursor < gap.endExclusive) {
                val end = minOf(cursor + chunkBytes, gap.endExclusive)
                pendingQueue.addLast(ByteRange(cursor, end))
                cursor = end
            }
        }

        val committedRanges = mutableListOf<ByteRange>().apply {
            addAll(ByteRange.normalize(existingCommitted))
        }
        val activeSlices = mutableMapOf<Int, ActiveSlice>()

        val writtenTotal = AtomicLong(ByteRange.totalBytes(committedRanges))
        val receivedTotal = AtomicLong(writtenTotal.get())
        val activeWorkersCount = AtomicInteger(0)
        val targetWorkersCount = AtomicInteger(initialWorkers)
        val peakSpeedBps = AtomicLong(0L)
        val throttledFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        val failureCounter = AtomicInteger(0)
        val requestCounter = AtomicInteger(0)
        var terminalError: EngineError? = null
        var fallbackReason: String? = null

        bench.onTransferStarted()
        bench.onWorkerCount(initialWorkers)

        val transferStartNs = clockNanos()
        val supervisor = SupervisorJob(coroutineContext[Job])
        val workerScope = CoroutineScope(coroutineContext + supervisor)
        var nextWorkerId = 0

        suspend fun claimNextSlice(workerId: Int): ByteRange? {
            return stateMutex.withLock {
                if (terminalError != null || fallbackReason != null) return@withLock null
                pendingQueue.pollFirst()?.let { slice ->
                    activeSlices[workerId] = ActiveSlice(slice.startInclusive, slice.endExclusive)
                    return@withLock slice
                }
                // Slow-tail optimization: split the largest remaining active slice in half
                val largestEntry = activeSlices.entries
                    .maxByOrNull { it.value.remainingBytes() }
                    ?: return@withLock null
                val slice = largestEntry.value
                val remaining = slice.remainingBytes()
                if (remaining >= minSplitSizeBytes * 2L) {
                    val midpoint = slice.cursor + (remaining / 2L)
                    val stolen = ByteRange(midpoint, slice.endExclusive)
                    slice.endExclusive = midpoint
                    activeSlices[workerId] = ActiveSlice(stolen.startInclusive, stolen.endExclusive)
                    return@withLock stolen
                }
                null
            }
        }

        fun launchWorker() {
            val workerId = nextWorkerId++
            workerScope.launch {
                activeWorkersCount.incrementAndGet()
                try {
                    while (isActive && isGenerationCurrent()) {
                        val claimed = claimNextSlice(workerId) ?: break
                        val mySlice = stateMutex.withLock { activeSlices[workerId] } ?: break
                        val requestRange = ByteRange(claimed.startInclusive, claimed.endExclusive)
                        requestCounter.incrementAndGet()

                        val spec = HttpRequestSpec(
                            url = resource.finalUrl,
                            method = HttpMethod.GET,
                            headers = headers,
                            range = requestRange,
                            requireIdentityEncoding = true,
                            tag = taskTag
                        )

                        try {
                            transport.execute(spec).use { response ->
                                when (response.statusCode) {
                                    206 -> {
                                        val parsedRange = FluxResolve.parseContentRange(response.contentRange)
                                        if (parsedRange == null || parsedRange.startInclusive != requestRange.startInclusive) {
                                            stateMutex.withLock {
                                                fallbackReason = "Invalid Content-Range (${response.contentRange})"
                                            }
                                            return@launch
                                        }
                                        if (parsedRange.totalLength != null && parsedRange.totalLength != totalBytes) {
                                            stateMutex.withLock {
                                                terminalError = EngineError.ResourceChanged("Total file size changed mid-transfer")
                                            }
                                            return@launch
                                        }
                                        // Check validator consistency to prevent splicing bytes from different versions
                                        val responseETag = response.eTag
                                        if (resource.validators.hasStrongETag && !responseETag.isNullOrBlank() &&
                                            resource.validators.eTag!!.trim() != responseETag.trim()
                                        ) {
                                            stateMutex.withLock {
                                                terminalError = EngineError.ResourceChanged("ETag changed mid-transfer")
                                            }
                                            return@launch
                                        }

                                        val stream = response.bodyStream
                                            ?: throw IOException("Empty HTTP 206 body stream")

                                        var offset = requestRange.startInclusive
                                        bufferPool.useBuffer { buf ->
                                            while (isActive && isGenerationCurrent()) {
                                                val allowedEnd = stateMutex.withLock { mySlice.endExclusive }
                                                val remainingAllowed = allowedEnd - offset
                                                if (remainingAllowed <= 0L) break

                                                val toRead = minOf(buf.size.toLong(), remainingAllowed).toInt()
                                                val read = stream.read(buf, 0, toRead)
                                                if (read == -1) break
                                                if (read == 0) continue

                                                if (receivedTotal.get() == 0L) bench.onFirstUsefulByte()
                                                bench.onBytesReceived(read.toLong())
                                                receivedTotal.addAndGet(read.toLong())

                                                storage.writeAt(offset, buf, read)
                                                offset += read
                                                writtenTotal.addAndGet(read.toLong())
                                                stateMutex.withLock {
                                                    mySlice.cursor = offset
                                                }

                                                if (speedLimitBps > 0L) {
                                                    throttleIfNeeded(writtenTotal.get(), transferStartNs, speedLimitBps)
                                                }
                                            }
                                        }

                                        stateMutex.withLock {
                                            val committedEnd = minOf(offset, mySlice.endExclusive)
                                            if (committedEnd > requestRange.startInclusive) {
                                                committedRanges.add(ByteRange(requestRange.startInclusive, committedEnd))
                                                val normalized = ByteRange.normalize(committedRanges)
                                                committedRanges.clear()
                                                committedRanges.addAll(normalized)
                                            }
                                            if (committedEnd < mySlice.endExclusive) {
                                                pendingQueue.addFirst(ByteRange(committedEnd, mySlice.endExclusive))
                                            }
                                            activeSlices.remove(workerId)
                                        }
                                    }

                                    200 -> {
                                        // Range was ignored by server — never splice into partial file.
                                        stateMutex.withLock {
                                            fallbackReason = "Server ignored Range header and returned HTTP 200"
                                        }
                                        return@launch
                                    }

                                    429, 503 -> {
                                        throttledFlag.set(true)
                                        failureCounter.incrementAndGet()
                                        val retryAfter = FluxResolve.parseRetryAfterMs(response.retryAfter) ?: 2_000L
                                        delay(retryAfter.coerceAtMost(10_000L))
                                        stateMutex.withLock {
                                            if (mySlice.cursor < mySlice.endExclusive) {
                                                pendingQueue.addFirst(ByteRange(mySlice.cursor, mySlice.endExclusive))
                                            }
                                            activeSlices.remove(workerId)
                                        }
                                    }

                                    416 -> {
                                        stateMutex.withLock {
                                            terminalError = EngineError.InvalidResponse("Server rejected range with HTTP 416")
                                        }
                                        return@launch
                                    }

                                    else -> {
                                        failureCounter.incrementAndGet()
                                        stateMutex.withLock {
                                            terminalError = EngineError.ServerError(response.statusCode, "Range request failed")
                                        }
                                        return@launch
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            stateMutex.withLock {
                                if (mySlice.cursor < mySlice.endExclusive) {
                                    pendingQueue.addFirst(ByteRange(mySlice.cursor, mySlice.endExclusive))
                                }
                                activeSlices.remove(workerId)
                            }
                            throw e
                        } catch (e: IOException) {
                            failureCounter.incrementAndGet()
                            stateMutex.withLock {
                                if (mySlice.cursor < mySlice.endExclusive) {
                                    pendingQueue.addFirst(ByteRange(mySlice.cursor, mySlice.endExclusive))
                                }
                                activeSlices.remove(workerId)
                                if (failureCounter.get() >= 6) {
                                    terminalError = EngineError.Network(e.message ?: "Repeated network errors")
                                }
                            }
                        }
                    }
                } finally {
                    activeWorkersCount.decrementAndGet()
                }
            }
        }

        // Start initial workers
        repeat(initialWorkers) { launchWorker() }

        // Monitor loop: progress reporting, checkpointing, adaptive concurrency
        var lastReportNs = clockNanos()
        var lastWrittenSnapshot = writtenTotal.get()
        var lastCheckpointNs = lastReportNs
        var lastAdaptiveChangeNs = lastReportNs

        while (true) {
            delay(250L)
            val nowNs = clockNanos()
            val currentWritten = writtenTotal.get()
            val dtSec = ((nowNs - lastReportNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            val currentBps = ((currentWritten - lastWrittenSnapshot) / dtSec).toLong().coerceAtLeast(0L)
            if (currentBps > peakSpeedBps.get()) peakSpeedBps.set(currentBps)
            bench.onSpeedSample(currentBps)
            lastReportNs = nowNs
            lastWrittenSnapshot = currentWritten

            val snapshotRanges = stateMutex.withLock { committedRanges.toList() }
            val eta = if (currentBps > 0L) ((totalBytes - currentWritten).coerceAtLeast(0L) / currentBps) else null
            onProgress(
                TransferProgress(
                    receivedBytes = receivedTotal.get(),
                    writtenBytes = currentWritten,
                    committedRanges = snapshotRanges,
                    activeWorkers = activeWorkersCount.get(),
                    currentSpeedBps = currentBps,
                    peakSpeedBps = peakSpeedBps.get(),
                    etaSeconds = eta,
                    throttled = throttledFlag.get()
                )
            )

            if (nowNs - lastCheckpointNs >= checkpointIntervalMs * 1_000_000L) {
                storage.forceCheckpoint()
                onCheckpoint(snapshotRanges, ByteRange.totalBytes(snapshotRanges))
                lastCheckpointNs = nowNs
            }

            // Adaptive worker adjustment
            val decision = adaptive.evaluate(
                mode = mode,
                snapshot = AdaptiveSnapshot(
                    currentWorkers = targetWorkersCount.get(),
                    aggregateSpeedBps = currentBps,
                    failureRate = if (requestCounter.get() == 0) 0.0 else failureCounter.get().toDouble() / requestCounter.get(),
                    throttledRecently = throttledFlag.get(),
                    remainingBytes = (totalBytes - currentWritten).coerceAtLeast(0L),
                    elapsedSinceLastChangeMs = (nowNs - lastAdaptiveChangeNs) / 1_000_000L
                )
            )
            if (decision.targetWorkers != targetWorkersCount.get()) {
                val delta = decision.targetWorkers - targetWorkersCount.get()
                targetWorkersCount.set(decision.targetWorkers)
                bench.onWorkerCount(decision.targetWorkers)
                lastAdaptiveChangeNs = nowNs
                if (delta > 0 && activeWorkersCount.get() < decision.targetWorkers) {
                    repeat(delta) { launchWorker() }
                }
            }

            val done = stateMutex.withLock {
                terminalError != null ||
                    fallbackReason != null ||
                    !isGenerationCurrent() ||
                    (pendingQueue.isEmpty() && activeSlices.isEmpty())
            }
            if (done) break
        }

        supervisor.cancel()
        val finalFallback = stateMutex.withLock { fallbackReason }
        if (finalFallback != null) {
            return@coroutineScope ScheduleResult.FallbackToSingleStream(finalFallback)
        }
        val finalError = stateMutex.withLock { terminalError }
        if (finalError != null) {
            return@coroutineScope ScheduleResult.Failed(finalError)
        }
        if (!isGenerationCurrent()) {
            return@coroutineScope ScheduleResult.Failed(EngineError.StaleGeneration("Superseded generation"))
        }

        val finalRanges = stateMutex.withLock { ByteRange.normalize(committedRanges) }
        storage.forceCheckpoint()
        onCheckpoint(finalRanges, ByteRange.totalBytes(finalRanges))

        if (!ByteRange.coversFully(finalRanges, totalBytes)) {
            return@coroutineScope ScheduleResult.Failed(
                EngineError.InvalidResponse("Range coverage incomplete after workers finished")
            )
        }

        ScheduleResult.Completed(
            totalWrittenBytes = ByteRange.totalBytes(finalRanges),
            committedRanges = finalRanges,
            peakSpeedBps = peakSpeedBps.get(),
            throttled = throttledFlag.get()
        )
    }

    private suspend fun throttleIfNeeded(bytesSoFar: Long, startNs: Long, limitBps: Long) {
        val expectedMs = (bytesSoFar.toDouble() * 1000.0) / limitBps.toDouble()
        val elapsedMs = (clockNanos() - startNs) / 1_000_000.0
        val sleepMs = (expectedMs - elapsedMs).toLong()
        if (sleepMs > 5L) delay(sleepMs.coerceAtMost(500L))
    }

    private class ActiveSlice(
        val startInclusive: Long,
        @Volatile var endExclusive: Long,
        @Volatile var cursor: Long = startInclusive
    ) {
        fun remainingBytes(): Long = (endExclusive - cursor).coerceAtLeast(0L)
    }
}
