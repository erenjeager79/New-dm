package dev.flux.engine.recovery

import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.model.DownloadTask
import dev.flux.engine.model.ResourceValidators
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Persistence contract implemented by Room in `:app` and by in-memory stores in JVM tests.
 */
interface DownloadRepository {
    suspend fun loadAll(): List<DownloadTask>
    suspend fun upsert(task: DownloadTask)
    suspend fun delete(taskId: String)
    suspend fun saveBenchmark(record: BenchmarkRecord)
    suspend fun loadBenchmarks(limit: Int = 50): List<BenchmarkRecord>
}

class InMemoryDownloadRepository : DownloadRepository {
    private val tasks = linkedMapOf<String, DownloadTask>()
    private val benchmarks = mutableListOf<BenchmarkRecord>()

    override suspend fun loadAll(): List<DownloadTask> = synchronized(tasks) { tasks.values.toList() }

    override suspend fun upsert(task: DownloadTask) {
        synchronized(tasks) { tasks[task.id] = task }
    }

    override suspend fun delete(taskId: String) {
        synchronized(tasks) { tasks.remove(taskId) }
    }

    override suspend fun saveBenchmark(record: BenchmarkRecord) {
        synchronized(benchmarks) {
            benchmarks.add(0, record)
            if (benchmarks.size > 100) benchmarks.removeAt(benchmarks.lastIndex)
        }
    }

    override suspend fun loadBenchmarks(limit: Int): List<BenchmarkRecord> =
        synchronized(benchmarks) { benchmarks.take(limit) }
}

/**
 * Bounded retry backoff, jitter, and validator-checked URL replacement (Section 11).
 */
class FluxRecovery(
    val maxRetries: Int = 5,
    private val baseBackoffMs: Long = 1_000L,
    private val maxBackoffMs: Long = 30_000L
) {
    fun shouldRetry(attemptIndex: Int): Boolean = attemptIndex < maxRetries

    fun nextRetryDelayMs(attemptIndex: Int, retryAfterMs: Long? = null): Long {
        if (retryAfterMs != null && retryAfterMs > 0L) {
            return retryAfterMs.coerceAtMost(maxBackoffMs * 2L)
        }
        val exponential = (baseBackoffMs * 2.0.pow(attemptIndex.coerceAtLeast(0))).toLong()
        val capped = min(exponential, maxBackoffMs)
        val jitter = Random.nextLong(0L, (capped / 4L).coerceAtLeast(1L))
        return capped + jitter
    }

    /**
     * Validates that a refreshed/expired download URL still points to the same resource bytes.
     */
    fun canReusePartialData(existing: ResourceValidators, refreshed: ResourceValidators): Boolean {
        if (!existing.canSafelyResume || !refreshed.canSafelyResume) return false
        return existing.matches(refreshed)
    }
}
