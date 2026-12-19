package dev.flux.engine.bench

import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.TransportKind
import dev.flux.engine.resolve.FluxResolve

data class BenchmarkRecord(
    val taskId: String,
    val redactedUrl: String,
    val transport: TransportKind,
    val negotiatedProtocol: String?,
    val resolveDurationMs: Long,
    val ttfbMs: Long?,
    val activeTransferDurationMs: Long,
    val verifyDurationMs: Long?,
    val publishDurationMs: Long?,
    val totalElapsedDurationMs: Long,
    val verifiedUsefulBytes: Long,
    val receivedPayloadBytes: Long,
    val discardedBytes: Long,
    val retryCount: Int,
    val workerCountHistory: List<Int>,
    val averageUsefulSpeedBps: Long,
    val peakSpeedBps: Long,
    val status: DownloadState,
    val timestampMs: Long = System.currentTimeMillis()
) {
    /**
     * Produces a redacted JSON diagnostic report without credentials, tokens, or fabricated fields.
     */
    fun toRedactedJson(): String = buildString {
        append("{")
        append("\"taskId\":\"").append(escape(taskId)).append("\",")
        append("\"url\":\"").append(escape(redactedUrl)).append("\",")
        append("\"transport\":\"").append(transport.name).append("\",")
        append("\"protocol\":").append(nullableString(negotiatedProtocol)).append(",")
        append("\"resolveMs\":").append(resolveDurationMs).append(",")
        append("\"ttfbMs\":").append(ttfbMs ?: "null").append(",")
        append("\"transferMs\":").append(activeTransferDurationMs).append(",")
        append("\"verifyMs\":").append(verifyDurationMs ?: "null").append(",")
        append("\"publishMs\":").append(publishDurationMs ?: "null").append(",")
        append("\"totalMs\":").append(totalElapsedDurationMs).append(",")
        append("\"verifiedUsefulBytes\":").append(verifiedUsefulBytes).append(",")
        append("\"receivedPayloadBytes\":").append(receivedPayloadBytes).append(",")
        append("\"discardedBytes\":").append(discardedBytes).append(",")
        append("\"retryCount\":").append(retryCount).append(",")
        append("\"workersHistory\":[").append(workerCountHistory.joinToString(",")).append("],")
        append("\"avgUsefulBps\":").append(averageUsefulSpeedBps).append(",")
        append("\"peakBps\":").append(peakSpeedBps).append(",")
        append("\"status\":\"").append(status.name).append("\",")
        append("\"timestampMs\":").append(timestampMs)
        append("}")
    }

    private fun nullableString(value: String?): String =
        if (value == null) "null" else "\"${escape(value)}\""

    private fun escape(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}

/**
 * Monotonic clock benchmark tracker (Section 13).
 * Primary metric: verifiedUsefulBytes / totalElapsedTime.
 */
class FluxBenchSession(
    private val taskId: String,
    rawUrl: String,
    private val transport: TransportKind,
    private val clockNanos: () -> Long = System::nanoTime
) {
    private val startNs: Long = clockNanos()
    private val redactedUrl: String = FluxResolve.redactUrl(rawUrl)
    private val workerHistory = mutableListOf<Int>()

    private var resolveMs: Long = 0L
    private var ttfbMs: Long? = null
    private var transferStartNs: Long? = null
    private var transferEndNs: Long? = null
    private var verifyMs: Long? = null
    private var publishMs: Long? = null
    private var protocol: String? = null
    private var receivedBytes: Long = 0L
    private var discardedBytes: Long = 0L
    private var peakBps: Long = 0L
    private var retryCount: Int = 0

    fun onResolved(durationMs: Long, negotiatedProtocol: String?) {
        resolveMs = durationMs
        protocol = negotiatedProtocol
    }

    fun onTransferStarted() {
        if (transferStartNs == null) transferStartNs = clockNanos()
    }

    fun onFirstUsefulByte() {
        if (ttfbMs == null) {
            ttfbMs = ((clockNanos() - startNs) / 1_000_000L).coerceAtLeast(0L)
        }
    }

    fun onWorkerCount(workers: Int) {
        if (workerHistory.lastOrNull() != workers) {
            workerHistory.add(workers)
        }
    }

    fun onBytesReceived(bytes: Long) {
        receivedBytes += bytes
    }

    fun onBytesDiscarded(bytes: Long) {
        discardedBytes += bytes
    }

    fun onSpeedSample(speedBps: Long) {
        if (speedBps > peakBps) peakBps = speedBps
    }

    fun onRetry() {
        retryCount++
    }

    fun onTransferFinished() {
        transferEndNs = clockNanos()
    }

    fun onVerifyFinished(durationMs: Long) {
        verifyMs = durationMs
    }

    fun onPublishFinished(durationMs: Long) {
        publishMs = durationMs
    }

    fun finish(verifiedUsefulBytes: Long, status: DownloadState): BenchmarkRecord {
        val endNs = clockNanos()
        val totalMs = ((endNs - startNs) / 1_000_000L).coerceAtLeast(1L)
        val tStart = transferStartNs ?: endNs
        val tEnd = transferEndNs ?: endNs
        val activeMs = ((tEnd - tStart) / 1_000_000L).coerceAtLeast(0L)
        val avgUsefulBps = ((verifiedUsefulBytes.toDouble() * 1000.0) / totalMs.toDouble()).toLong()

        return BenchmarkRecord(
            taskId = taskId,
            redactedUrl = redactedUrl,
            transport = transport,
            negotiatedProtocol = protocol,
            resolveDurationMs = resolveMs,
            ttfbMs = ttfbMs,
            activeTransferDurationMs = activeMs,
            verifyDurationMs = verifyMs,
            publishDurationMs = publishMs,
            totalElapsedDurationMs = totalMs,
            verifiedUsefulBytes = verifiedUsefulBytes,
            receivedPayloadBytes = receivedBytes,
            discardedBytes = discardedBytes,
            retryCount = retryCount,
            workerCountHistory = workerHistory.toList(),
            averageUsefulSpeedBps = avgUsefulBps,
            peakSpeedBps = peakBps,
            status = status
        )
    }
}
