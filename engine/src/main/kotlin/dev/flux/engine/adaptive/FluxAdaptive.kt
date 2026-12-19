package dev.flux.engine.adaptive

import dev.flux.engine.model.AdaptiveMode
import kotlin.math.max
import kotlin.math.min

data class AdaptiveSnapshot(
    val currentWorkers: Int,
    val aggregateSpeedBps: Long,
    val failureRate: Double,
    val throttledRecently: Boolean,
    val remainingBytes: Long?,
    val elapsedSinceLastChangeMs: Long
)

enum class BottleneckKind {
    NONE,
    SMALL_TRANSFER,
    SERVER_THROTTLING,
    HIGH_FAILURE_RATE,
    DIMINISHING_RETURNS,
    NETWORK_OR_STORAGE
}

data class AdaptiveDecision(
    val targetWorkers: Int,
    val reason: BottleneckKind
)

/**
 * Measurement-driven adaptive concurrency controller (Section 09).
 * Uses EMA throughput smoothing, hysteresis, cooldowns, and avoids experimenting on small files.
 */
class FluxAdaptive(
    private val minWorkers: Int = 1,
    private val maxAutoWorkers: Int = 8,
    private val cooldownMs: Long = 4_000L,
    private val scaleUpThresholdRatio: Double = 1.12,
    private val smallFileThresholdBytes: Long = 4L * 1024L * 1024L
) {
    private var smoothedSpeedBps: Double = 0.0
    private var speedAtLastIncreaseBps: Double = 0.0
    private var workersAtLastIncrease: Int = 1

    fun reset() {
        smoothedSpeedBps = 0.0
        speedAtLastIncreaseBps = 0.0
        workersAtLastIncrease = 1
    }

    fun initialWorkers(
        mode: AdaptiveMode,
        supportsRanges: Boolean,
        totalBytes: Long?,
        learnedWorkers: Int? = null
    ): Int {
        if (!supportsRanges) return 1
        mode.fixedWorkers?.let { return it.coerceIn(1, 16) }
        if (totalBytes != null && totalBytes < smallFileThresholdBytes) return 1
        if (learnedWorkers != null) return learnedWorkers.coerceIn(minWorkers, maxAutoWorkers)
        return min(4, maxAutoWorkers).coerceAtLeast(2)
    }

    fun recommendedChunkSizeBytes(totalBytes: Long, workers: Int): Long {
        val safeWorkers = max(1, workers)
        val rawShare = totalBytes / (safeWorkers * 4L)
        return rawShare.coerceIn(256L * 1024L, 8L * 1024L * 1024L)
    }

    fun evaluate(mode: AdaptiveMode, snapshot: AdaptiveSnapshot): AdaptiveDecision {
        mode.fixedWorkers?.let { fixed ->
            return AdaptiveDecision(fixed.coerceIn(1, 16), BottleneckKind.NONE)
        }

        // Smooth throughput with EMA (alpha = 0.35)
        smoothedSpeedBps = if (smoothedSpeedBps <= 0.0) {
            snapshot.aggregateSpeedBps.toDouble()
        } else {
            0.35 * snapshot.aggregateSpeedBps + 0.65 * smoothedSpeedBps
        }

        val current = snapshot.currentWorkers.coerceIn(minWorkers, maxAutoWorkers)

        if (snapshot.throttledRecently) {
            val reduced = max(minWorkers, (current / 2).coerceAtLeast(1))
            return AdaptiveDecision(reduced, BottleneckKind.SERVER_THROTTLING)
        }

        if (snapshot.failureRate > 0.25 && current > minWorkers) {
            return AdaptiveDecision(max(minWorkers, current - 1), BottleneckKind.HIGH_FAILURE_RATE)
        }

        if (snapshot.remainingBytes != null && snapshot.remainingBytes < smallFileThresholdBytes) {
            return AdaptiveDecision(current, BottleneckKind.SMALL_TRANSFER)
        }

        if (snapshot.elapsedSinceLastChangeMs < cooldownMs) {
            return AdaptiveDecision(current, BottleneckKind.NONE)
        }

        // Roll back if the last scale-up failed to improve useful throughput
        if (current > workersAtLastIncrease && speedAtLastIncreaseBps > 0.0) {
            if (smoothedSpeedBps < speedAtLastIncreaseBps * 1.03) {
                return AdaptiveDecision(max(minWorkers, current - 1), BottleneckKind.DIMINISHING_RETURNS)
            }
        }

        if (current < maxAutoWorkers && smoothedSpeedBps > 0.0) {
            val shouldScaleUp = speedAtLastIncreaseBps <= 0.0 ||
                smoothedSpeedBps >= speedAtLastIncreaseBps * scaleUpThresholdRatio
            if (shouldScaleUp) {
                speedAtLastIncreaseBps = smoothedSpeedBps
                workersAtLastIncrease = current
                return AdaptiveDecision(min(maxAutoWorkers, current + 2), BottleneckKind.NONE)
            }
        }

        return AdaptiveDecision(current, BottleneckKind.NETWORK_OR_STORAGE)
    }
}
