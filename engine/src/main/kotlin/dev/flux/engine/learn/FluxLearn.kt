package dev.flux.engine.learn

import dev.flux.engine.model.FileSizeCategory
import dev.flux.engine.model.NetworkCategory
import dev.flux.engine.model.TransportKind
import java.net.URI
import java.util.Locale

data class LearnedProfileKey(
    val host: String,
    val network: NetworkCategory,
    val sizeCategory: FileSizeCategory,
    val transport: TransportKind
) {
    fun storageKey(): String = "${host.lowercase(Locale.ROOT)}|${network.name}|${sizeCategory.name}|${transport.name}"
}

data class LearnedProfile(
    val host: String,
    val network: NetworkCategory,
    val sizeCategory: FileSizeCategory,
    val transport: TransportKind,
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
    val confidence: Double
        get() = (observations.toDouble() / 5.0).coerceIn(0.0, 1.0) * (1.0 - failureRate.coerceIn(0.0, 1.0))

    fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
}

data class TransferObservation(
    val url: String,
    val network: NetworkCategory,
    val totalBytes: Long,
    val transport: TransportKind,
    val workersUsed: Int,
    val chunkSizeBytes: Long,
    val throughputBps: Long,
    val initLatencyMs: Long,
    val durationMs: Long,
    val retryCount: Int,
    val completedCleanly: Boolean,
    val throttled: Boolean,
    val rangeReliable: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

interface ProfileStore {
    suspend fun get(key: LearnedProfileKey): LearnedProfile?
    suspend fun upsert(profile: LearnedProfile)
    suspend fun clearAll()
}

/**
 * Lightweight local performance learning (Section 12).
 * Never stores full/signed URLs, ignores failed/cancelled/short/throttled transfers,
 * and rolls back on throughput regressions.
 */
class FluxLearn(
    private val store: ProfileStore,
    private val profileTtlMs: Long = 14L * 24L * 60L * 60L * 1000L,
    private val minObservationsForGuidance: Int = 2,
    private val minDurationMsToLearn: Long = 2_000L
) {
    var enabled: Boolean = true

    suspend fun suggestWorkers(
        url: String,
        network: NetworkCategory,
        totalBytes: Long?,
        transport: TransportKind,
        nowMs: Long = System.currentTimeMillis()
    ): Int? {
        if (!enabled) return null
        val host = extractHost(url) ?: return null
        val key = LearnedProfileKey(host, network, FileSizeCategory.fromBytes(totalBytes), transport)
        val profile = store.get(key) ?: return null
        if (profile.isExpired(nowMs) || !profile.rangeReliable) return null
        if (profile.observations < minObservationsForGuidance || profile.confidence < 0.45) return null
        return profile.effectiveWorkers.coerceIn(1, 16)
    }

    suspend fun record(observation: TransferObservation) {
        if (!enabled) return
        // Ignore noisy, failed, cancelled, throttled, or very short transfers
        if (!observation.completedCleanly || observation.throttled) return
        if (observation.durationMs < minDurationMsToLearn || observation.totalBytes < 1_048_576L) return

        val host = extractHost(observation.url) ?: return
        val key = LearnedProfileKey(
            host = host,
            network = observation.network,
            sizeCategory = FileSizeCategory.fromBytes(observation.totalBytes),
            transport = observation.transport
        )
        val existing = store.get(key)?.takeUnless { it.isExpired(observation.timestampMs) }
        val failureSample = if (observation.retryCount > 0) 0.25 else 0.0

        val updated = if (existing == null) {
            LearnedProfile(
                host = key.host,
                network = key.network,
                sizeCategory = key.sizeCategory,
                transport = key.transport,
                effectiveWorkers = observation.workersUsed.coerceIn(1, 16),
                effectiveChunkBytes = observation.chunkSizeBytes,
                avgThroughputBps = observation.throughputBps,
                avgInitLatencyMs = observation.initLatencyMs,
                failureRate = failureSample,
                rangeReliable = observation.rangeReliable,
                observations = 1,
                updatedAtMs = observation.timestampMs,
                expiresAtMs = observation.timestampMs + profileTtlMs
            )
        } else {
            val n = existing.observations + 1
            val regression = observation.throughputBps < (existing.avgThroughputBps * 0.70)
            val chosenWorkers = if (regression && observation.workersUsed > existing.effectiveWorkers) {
                // Roll back to prior better worker count
                existing.effectiveWorkers
            } else if (observation.throughputBps > existing.avgThroughputBps) {
                observation.workersUsed.coerceIn(1, 16)
            } else {
                existing.effectiveWorkers
            }
            val chosenChunk = if (observation.throughputBps > existing.avgThroughputBps) {
                observation.chunkSizeBytes
            } else {
                existing.effectiveChunkBytes
            }
            existing.copy(
                effectiveWorkers = chosenWorkers,
                effectiveChunkBytes = chosenChunk,
                avgThroughputBps = ((existing.avgThroughputBps * 0.65) + (observation.throughputBps * 0.35)).toLong(),
                avgInitLatencyMs = ((existing.avgInitLatencyMs * 0.65) + (observation.initLatencyMs * 0.35)).toLong(),
                failureRate = (existing.failureRate * 0.7) + (failureSample * 0.3),
                rangeReliable = existing.rangeReliable && observation.rangeReliable,
                observations = n,
                updatedAtMs = observation.timestampMs,
                expiresAtMs = observation.timestampMs + profileTtlMs
            )
        }
        store.upsert(updated)
    }

    suspend fun resetAll() {
        store.clearAll()
    }

    companion object {
        fun extractHost(rawUrl: String): String? =
            runCatching { URI(rawUrl).host?.lowercase(Locale.ROOT) }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
