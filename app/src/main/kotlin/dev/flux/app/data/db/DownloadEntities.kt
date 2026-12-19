package dev.flux.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.learn.LearnedProfile
import dev.flux.engine.model.AdaptiveMode
import dev.flux.engine.model.ByteRange
import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.DownloadTask
import dev.flux.engine.model.FileSizeCategory
import dev.flux.engine.model.NetworkCategory
import dev.flux.engine.model.ResourceValidators
import dev.flux.engine.model.TransportKind

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val url: String,
    val finalUrl: String?,
    val fileName: String,
    val mimeType: String?,
    val tempFilePath: String?,
    val destinationUri: String?,
    val expectedSha256: String?,
    val state: String,
    val generation: Long,
    val totalBytes: Long?,
    val receivedBytes: Long,
    val writtenBytes: Long,
    val checkpointedBytes: Long,
    val verifiedBytes: Long,
    val publishedBytes: Long,
    val committedRangesEncoded: String,
    val supportsRanges: Boolean,
    val eTag: String?,
    val lastModified: String?,
    val adaptiveMode: String,
    val transport: String,
    val negotiatedProtocol: String?,
    val retryCount: Int,
    val averageSpeedBps: Long,
    val peakSpeedBps: Long,
    val ttfbMs: Long?,
    val resolveDurationMs: Long?,
    val transferDurationMs: Long?,
    val verifyDurationMs: Long?,
    val publishDurationMs: Long?,
    val lastError: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toDomain(): DownloadTask = DownloadTask(
        id = id,
        url = url,
        finalUrl = finalUrl,
        fileName = fileName,
        mimeType = mimeType,
        tempFilePath = tempFilePath,
        destinationUri = destinationUri,
        expectedSha256 = expectedSha256,
        state = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.PAUSED),
        generation = generation,
        totalBytes = totalBytes,
        receivedBytes = receivedBytes,
        writtenBytes = writtenBytes,
        checkpointedBytes = checkpointedBytes,
        verifiedBytes = verifiedBytes,
        publishedBytes = publishedBytes,
        committedRanges = decodeRanges(committedRangesEncoded),
        supportsRanges = supportsRanges,
        validators = ResourceValidators(eTag, lastModified, totalBytes),
        averageSpeedBps = averageSpeedBps,
        peakSpeedBps = peakSpeedBps,
        retryCount = retryCount,
        adaptiveMode = runCatching { AdaptiveMode.valueOf(adaptiveMode) }.getOrDefault(AdaptiveMode.AUTO),
        transport = runCatching { TransportKind.valueOf(transport) }.getOrDefault(TransportKind.OKHTTP),
        negotiatedProtocol = negotiatedProtocol,
        lastError = lastError,
        ttfbMs = ttfbMs,
        resolveDurationMs = resolveDurationMs,
        transferDurationMs = transferDurationMs,
        verifyDurationMs = verifyDurationMs,
        publishDurationMs = publishDurationMs,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    companion object {
        fun fromDomain(task: DownloadTask): DownloadTaskEntity = DownloadTaskEntity(
            id = task.id,
            url = task.url,
            finalUrl = task.finalUrl,
            fileName = task.fileName,
            mimeType = task.mimeType,
            tempFilePath = task.tempFilePath,
            destinationUri = task.destinationUri,
            expectedSha256 = task.expectedSha256,
            state = task.state.name,
            generation = task.generation,
            totalBytes = task.totalBytes,
            receivedBytes = task.receivedBytes,
            writtenBytes = task.writtenBytes,
            checkpointedBytes = task.checkpointedBytes,
            verifiedBytes = task.verifiedBytes,
            publishedBytes = task.publishedBytes,
            committedRangesEncoded = encodeRanges(task.committedRanges),
            supportsRanges = task.supportsRanges,
            eTag = task.validators.eTag,
            lastModified = task.validators.lastModified,
            adaptiveMode = task.adaptiveMode.name,
            transport = task.transport.name,
            negotiatedProtocol = task.negotiatedProtocol,
            retryCount = task.retryCount,
            averageSpeedBps = task.averageSpeedBps,
            peakSpeedBps = task.peakSpeedBps,
            ttfbMs = task.ttfbMs,
            resolveDurationMs = task.resolveDurationMs,
            transferDurationMs = task.transferDurationMs,
            verifyDurationMs = task.verifyDurationMs,
            publishDurationMs = task.publishDurationMs,
            lastError = task.lastError,
            createdAtMs = task.createdAtMs,
            updatedAtMs = task.updatedAtMs
        )

        private fun encodeRanges(ranges: List<ByteRange>): String =
            ranges.joinToString(",") { "${it.startInclusive}-${it.endExclusive}" }

        private fun decodeRanges(encoded: String): List<ByteRange> {
            if (encoded.isBlank()) return emptyList()
            return encoded.split(',').mapNotNull { token ->
                val parts = token.split('-')
                if (parts.size != 2) return@mapNotNull null
                val s = parts[0].toLongOrNull() ?: return@mapNotNull null
                val e = parts[1].toLongOrNull() ?: return@mapNotNull null
                if (s >= 0L && e >= s) ByteRange(s, e) else null
            }
        }
    }
}

@Entity(tableName = "benchmarks")
data class BenchmarkEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val taskId: String,
    val redactedUrl: String,
    val transport: String,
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
    val workerCountHistoryCsv: String,
    val averageUsefulSpeedBps: Long,
    val peakSpeedBps: Long,
    val status: String,
    val timestampMs: Long
) {
    fun toDomain(): BenchmarkRecord = BenchmarkRecord(
        taskId = taskId,
        redactedUrl = redactedUrl,
        transport = runCatching { TransportKind.valueOf(transport) }.getOrDefault(TransportKind.OKHTTP),
        negotiatedProtocol = negotiatedProtocol,
        resolveDurationMs = resolveDurationMs,
        ttfbMs = ttfbMs,
        activeTransferDurationMs = activeTransferDurationMs,
        verifyDurationMs = verifyDurationMs,
        publishDurationMs = publishDurationMs,
        totalElapsedDurationMs = totalElapsedDurationMs,
        verifiedUsefulBytes = verifiedUsefulBytes,
        receivedPayloadBytes = receivedPayloadBytes,
        discardedBytes = discardedBytes,
        retryCount = retryCount,
        workerCountHistory = workerCountHistoryCsv.split(',').mapNotNull { it.toIntOrNull() },
        averageUsefulSpeedBps = averageUsefulSpeedBps,
        peakSpeedBps = peakSpeedBps,
        status = runCatching { DownloadState.valueOf(status) }.getOrDefault(DownloadState.COMPLETED),
        timestampMs = timestampMs
    )

    companion object {
        fun fromDomain(r: BenchmarkRecord): BenchmarkEntity = BenchmarkEntity(
            taskId = r.taskId,
            redactedUrl = r.redactedUrl,
            transport = r.transport.name,
            negotiatedProtocol = r.negotiatedProtocol,
            resolveDurationMs = r.resolveDurationMs,
            ttfbMs = r.ttfbMs,
            activeTransferDurationMs = r.activeTransferDurationMs,
            verifyDurationMs = r.verifyDurationMs,
            publishDurationMs = r.publishDurationMs,
            totalElapsedDurationMs = r.totalElapsedDurationMs,
            verifiedUsefulBytes = r.verifiedUsefulBytes,
            receivedPayloadBytes = r.receivedPayloadBytes,
            discardedBytes = r.discardedBytes,
            retryCount = r.retryCount,
            workerCountHistoryCsv = r.workerCountHistory.joinToString(","),
            averageUsefulSpeedBps = r.averageUsefulSpeedBps,
            peakSpeedBps = r.peakSpeedBps,
            status = r.status.name,
            timestampMs = r.timestampMs
        )
    }
}

@Entity(tableName = "learned_profiles")
data class LearnedProfileEntity(
    @PrimaryKey val profileKey: String,
    val host: String,
    val network: String,
    val sizeCategory: String,
    val transport: String,
    val effectiveWorkers: Int,
    val effectiveChunkBytes: Long,
    val avgThroughputBps: Long,
    val avgInitLatencyMs: Long,
    val failureRate: Double,
    val rangeReliable: Boolean,
    val observations: Int,
    val updatedAtMs: Long,
    val expiresAtMs: Long
) {
    fun toDomain(): LearnedProfile = LearnedProfile(
        host = host,
        network = runCatching { NetworkCategory.valueOf(network) }.getOrDefault(NetworkCategory.UNKNOWN),
        sizeCategory = runCatching { FileSizeCategory.valueOf(sizeCategory) }.getOrDefault(FileSizeCategory.MEDIUM),
        transport = runCatching { TransportKind.valueOf(transport) }.getOrDefault(TransportKind.OKHTTP),
        effectiveWorkers = effectiveWorkers,
        effectiveChunkBytes = effectiveChunkBytes,
        avgThroughputBps = avgThroughputBps,
        avgInitLatencyMs = avgInitLatencyMs,
        failureRate = failureRate,
        rangeReliable = rangeReliable,
        observations = observations,
        updatedAtMs = updatedAtMs,
        expiresAtMs = expiresAtMs
    )

    companion object {
        fun fromDomain(profileKey: String, p: LearnedProfile): LearnedProfileEntity = LearnedProfileEntity(
            profileKey = profileKey,
            host = p.host,
            network = p.network.name,
            sizeCategory = p.sizeCategory.name,
            transport = p.transport.name,
            effectiveWorkers = p.effectiveWorkers,
            effectiveChunkBytes = p.effectiveChunkBytes,
            avgThroughputBps = p.avgThroughputBps,
            avgInitLatencyMs = p.avgInitLatencyMs,
            failureRate = p.failureRate,
            rangeReliable = p.rangeReliable,
            observations = p.observations,
            updatedAtMs = p.updatedAtMs,
            expiresAtMs = p.expiresAtMs
        )
    }
}
