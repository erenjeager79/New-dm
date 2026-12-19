package dev.flux.engine.adaptive

import dev.flux.engine.model.AdaptiveMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxAdaptiveTest {

    @Test
    fun skipsParallelExperimentationOnSmallDownloads() {
        val adaptive = FluxAdaptive(smallFileThresholdBytes = 4L * 1024L * 1024L)
        val workers = adaptive.initialWorkers(
            mode = AdaptiveMode.AUTO,
            supportsRanges = true,
            totalBytes = 512L * 1024L
        )
        assertEquals(1, workers)
    }

    @Test
    fun respectsFixedWorkerModes() {
        val adaptive = FluxAdaptive()
        assertEquals(8, adaptive.initialWorkers(AdaptiveMode.W8, supportsRanges = true, totalBytes = 100_000_000L))
        assertEquals(1, adaptive.initialWorkers(AdaptiveMode.W8, supportsRanges = false, totalBytes = 100_000_000L))
    }

    @Test
    fun backsOffImmediatelyWhenThrottled() {
        val adaptive = FluxAdaptive()
        val decision = adaptive.evaluate(
            mode = AdaptiveMode.AUTO,
            snapshot = AdaptiveSnapshot(
                currentWorkers = 8,
                aggregateSpeedBps = 5_000_000L,
                failureRate = 0.0,
                throttledRecently = true,
                remainingBytes = 50_000_000L,
                elapsedSinceLastChangeMs = 10_000L
            )
        )
        assertEquals(4, decision.targetWorkers)
        assertEquals(BottleneckKind.SERVER_THROTTLING, decision.reason)
    }

    @Test
    fun respectsCooldownBeforeScaling() {
        val adaptive = FluxAdaptive(cooldownMs = 5_000L)
        val decision = adaptive.evaluate(
            mode = AdaptiveMode.AUTO,
            snapshot = AdaptiveSnapshot(
                currentWorkers = 2,
                aggregateSpeedBps = 10_000_000L,
                failureRate = 0.0,
                throttledRecently = false,
                remainingBytes = 100_000_000L,
                elapsedSinceLastChangeMs = 1_000L
            )
        )
        assertEquals(2, decision.targetWorkers)
        assertTrue(decision.reason == BottleneckKind.NONE)
    }
}
