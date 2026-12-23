package dev.flux.engine.controller

import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.bench.FluxBenchSession
import dev.flux.engine.learn.FluxLearn
import dev.flux.engine.learn.TransferObservation
import dev.flux.engine.model.AdaptiveMode
import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.DownloadStateTransitions
import dev.flux.engine.model.DownloadTask
import dev.flux.engine.model.NetworkCategory
import dev.flux.engine.model.TransportKind
import dev.flux.engine.recovery.DownloadRepository
import dev.flux.engine.recovery.FluxRecovery
import dev.flux.engine.resolve.FluxResolve
import dev.flux.engine.scheduler.FluxScheduler
import dev.flux.engine.storage.FluxStorageSession
import dev.flux.engine.transport.HttpTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

fun interface FilePublisher {
    /**
     * Publishes a verified temporary file to final user storage (MediaStore / SAF / directory).
     * Returns the final destination URI/path. The caller deletes the temp file only after this succeeds.
     */
    suspend fun publish(task: DownloadTask, tempFile: File): String
}

data class EngineConfig(
    val adaptiveMode: AdaptiveMode = AdaptiveMode.AUTO,
    val maxSimultaneousDownloads: Int = 1,
    val wifiOnly: Boolean = false,
    val globalSpeedLimitBps: Long = 0L,
    val autoRetry: Boolean = true,
    val learningEnabled: Boolean = true,
    val networkCategoryProvider: () -> NetworkCategory = { NetworkCategory.UNKNOWN },
    val isWifiConnectedProvider: () -> Boolean = { true }
)

/**
 * Authoritative single-controller lifecycle orchestrator (Section 05).
 * Enforces valid state transitions, generation fencing, duplicate-start prevention,
 * and strict temp-file preservation until publication completes.
 */
class FluxController(
    private val tempDirectory: File,
    private val transport: HttpTransport,
    private val resolve: FluxResolve,
    private val scheduler: FluxScheduler,
    private val repository: DownloadRepository,
    private val recovery: FluxRecovery = FluxRecovery(),
    private val learn: FluxLearn? = null,
    private val publisher: FilePublisher,
    private val clockNanos: () -> Long = System::nanoTime,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val tasksFlow = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    private val benchmarksFlow = MutableStateFlow<List<BenchmarkRecord>>(emptyList())
    private val stateMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    // Session headers (Cookie, User-Agent, Referer) stay strictly in memory and are never persisted or exported.
    private val ephemeralHeaders = ConcurrentHashMap<String, Map<String, String>>()

    @Volatile
    private var config: EngineConfig = EngineConfig()

    @Volatile
    private var concurrencySemaphore = Semaphore(1)

    init {
        tempDirectory.mkdirs()
    }

    suspend fun restoreFromPersistence() {
        val stored = repository.loadAll()
        val restored = stored.associateBy { it.id }.mapValues { (_, task) ->
            // On process restart, any previously active task becomes safely PAUSED for resume.
            if (task.state.isActive || task.state == DownloadState.PAUSING) {
                task.copy(state = DownloadState.PAUSED, activeWorkers = 0, currentSpeedBps = 0L)
            } else {
                task
            }
        }
        stateMutex.withLock {
            tasksFlow.value = restored
        }
        benchmarksFlow.value = repository.loadBenchmarks(50)
    }

    fun updateConfig(newConfig: EngineConfig) {
        val oldLimit = config.maxSimultaneousDownloads
        config = newConfig
        learn?.enabled = newConfig.learningEnabled
        if (newConfig.maxSimultaneousDownloads != oldLimit) {
            concurrencySemaphore = Semaphore(newConfig.maxSimultaneousDownloads.coerceIn(1, 8))
        }
    }

    fun observeAll(): Flow<List<DownloadTask>> =
        tasksFlow.asStateFlow().map { map -> map.values.sortedByDescending { it.createdAtMs } }

    fun observe(taskId: String): Flow<DownloadTask?> =
        tasksFlow.asStateFlow().map { it[taskId] }

    fun observeBenchmarks(): Flow<List<BenchmarkRecord>> = benchmarksFlow.asStateFlow()

    suspend fun enqueue(
        rawUrl: String,
        expectedSha256: String? = null,
        adaptiveMode: AdaptiveMode = config.adaptiveMode,
        startImmediately: Boolean = true,
        requestHeaders: Map<String, String> = emptyMap(),
        suggestedFileName: String? = null
    ): DownloadTask {
        val validated = FluxResolve.validateUrl(rawUrl)
        val existingNames = tasksFlow.value.values.mapTo(mutableSetOf()) { it.fileName }
        val fallbackName = suggestedFileName?.takeIf { it.isNotBlank() }
            ?: FluxResolve.extractFileName(null, validated, null)
        val guessedName = FluxResolve.resolveConflict(
            FluxResolve.sanitizeFileName(fallbackName),
            existingNames
        )
        val taskId = UUID.randomUUID().toString()
        val tempFile = File(tempDirectory, "$taskId.part")
        val cleanHeaders = sanitizeRequestHeaders(requestHeaders)
        if (cleanHeaders.isNotEmpty()) {
            ephemeralHeaders[taskId] = cleanHeaders
        }
        val initial = DownloadTask(
            id = taskId,
            url = validated,
            fileName = guessedName,
            tempFilePath = tempFile.absolutePath,
            expectedSha256 = expectedSha256?.takeIf { it.isNotBlank() },
            state = DownloadState.QUEUED,
            generation = 1L,
            adaptiveMode = adaptiveMode,
            transport = TransportKind.OKHTTP
        )
        stateMutex.withLock {
            tasksFlow.update { it + (taskId to initial) }
            repository.upsert(initial)
        }
        if (startImmediately) {
            launchTask(taskId, initial.generation)
        }
        return initial
    }

    suspend fun pause(taskId: String) {
        val generationToCancel = stateMutex.withLock {
            val task = tasksFlow.value[taskId] ?: return
            if (!DownloadStateTransitions.canTransition(task.state, DownloadState.PAUSING)) return
            val updated = task.copy(
                state = DownloadState.PAUSING,
                activeWorkers = 0,
                currentSpeedBps = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            tasksFlow.update { it + (taskId to updated) }
            repository.upsert(updated)
            task.generation
        }
        transport.cancelByTag("$taskId:$generationToCancel")
        activeJobs.remove(taskId)?.cancel()
        transition(taskId, DownloadState.PAUSED) { it.copy(activeWorkers = 0, currentSpeedBps = 0L) }
    }

    suspend fun resume(taskId: String) {
        val nextGen = stateMutex.withLock {
            val task = tasksFlow.value[taskId] ?: return
            if (activeJobs[taskId]?.isActive == true) return
            if (task.state == DownloadState.COMPLETED) return
            if (!DownloadStateTransitions.canTransition(task.state, DownloadState.QUEUED)) return
            val gen = task.generation + 1L
            val updated = task.copy(
                state = DownloadState.QUEUED,
                generation = gen,
                lastError = null,
                updatedAtMs = System.currentTimeMillis()
            )
            tasksFlow.update { it + (taskId to updated) }
            repository.upsert(updated)
            gen
        }
        launchTask(taskId, nextGen)
    }

    suspend fun retry(taskId: String) = resume(taskId)

    suspend fun restart(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        val tempFilePath: String?
        val nextGen: Long
        stateMutex.withLock {
            val task = tasksFlow.value[taskId] ?: return
            tempFilePath = task.tempFilePath
            nextGen = task.generation + 1L
            val reset = task.copy(
                state = DownloadState.QUEUED,
                generation = nextGen,
                receivedBytes = 0L,
                writtenBytes = 0L,
                checkpointedBytes = 0L,
                verifiedBytes = 0L,
                publishedBytes = 0L,
                committedRanges = emptyList(),
                lastError = null,
                retryCount = 0,
                updatedAtMs = System.currentTimeMillis()
            )
            tasksFlow.update { it + (taskId to reset) }
            repository.upsert(reset)
        }
        // Only delete partial data after stopping active writers
        if (tempFilePath != null) {
            runCatching { File(tempFilePath).delete() }
        }
        launchTask(taskId, nextGen)
    }

    suspend fun cancel(taskId: String, deletePartial: Boolean = true) {
        val tempPath: String?
        val gen: Long
        stateMutex.withLock {
            val task = tasksFlow.value[taskId] ?: return
            gen = task.generation
            tempPath = task.tempFilePath
            val updated = task.copy(
                state = DownloadState.CANCELLED,
                generation = gen + 1L,
                activeWorkers = 0,
                currentSpeedBps = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            tasksFlow.update { it + (taskId to updated) }
            repository.upsert(updated)
        }
        transport.cancelByTag("$taskId:$gen")
        activeJobs.remove(taskId)?.cancel()
        ephemeralHeaders.remove(taskId)
        if (deletePartial && tempPath != null) {
            runCatching { File(tempPath).delete() }
        }
    }

    suspend fun removeRecord(taskId: String, deleteTempFile: Boolean = true) {
        cancel(taskId, deletePartial = deleteTempFile)
        ephemeralHeaders.remove(taskId)
        stateMutex.withLock {
            tasksFlow.update { it - taskId }
            repository.delete(taskId)
        }
    }

    suspend fun pauseAll() {
        tasksFlow.value.values
            .filter { it.state.isActive || it.state == DownloadState.QUEUED || it.state == DownloadState.RETRY_WAIT }
            .forEach { pause(it.id) }
    }

    suspend fun resumeAll() {
        tasksFlow.value.values
            .filter { it.state == DownloadState.PAUSED || it.state == DownloadState.WAITING_FOR_NETWORK }
            .forEach { resume(it.id) }
    }

    private fun launchTask(taskId: String, generation: Long) {
        val job = scope.launch {
            concurrencySemaphore.withPermit {
                executeTask(taskId, generation)
            }
        }
        activeJobs[taskId] = job
        job.invokeOnCompletion {
            activeJobs.remove(taskId, job)
        }
    }

    private suspend fun executeTask(taskId: String, generation: Long) {
        val snapshot = tasksFlow.value[taskId] ?: return
        if (snapshot.generation != generation) return

        if (config.wifiOnly && !config.isWifiConnectedProvider()) {
            transition(taskId, DownloadState.WAITING_FOR_NETWORK, generation)
            return
        }

        val bench = FluxBenchSession(taskId, snapshot.url, snapshot.transport, clockNanos)
        val tag = "$taskId:$generation"
        val isGenCurrent: () -> Boolean = { tasksFlow.value[taskId]?.generation == generation }

        try {
            transition(taskId, DownloadState.RESOLVING, generation)
            val existingNames = tasksFlow.value.values.filter { it.id != taskId }.mapTo(mutableSetOf()) { it.fileName }
            val taskHeaders = ephemeralHeaders[taskId].orEmpty()
            val resolved = resolve.resolve(
                rawUrl = snapshot.url,
                headers = taskHeaders,
                existingFileNames = existingNames,
                tag = tag
            )
            if (!isGenCurrent()) return

            if (resolved.isHtmlPage) {
                failTask(taskId, generation, "Server returned an HTML webpage instead of a downloadable file.", bench)
                return
            }

            bench.onResolved(resolved.resolveDurationMs, resolved.negotiatedProtocol)

            val tempFile = File(snapshot.tempFilePath ?: File(tempDirectory, "$taskId.part").absolutePath)
            if (!FluxStorageSession.hasUsableSpace(tempDirectory, resolved.contentLength)) {
                transition(taskId, DownloadState.WAITING_FOR_STORAGE, generation) {
                    it.copy(lastError = "Insufficient free storage space")
                }
                return
            }

            // Validate identity before reusing existing partial data
            var effectiveCommitted = snapshot.committedRanges
            if (effectiveCommitted.isNotEmpty() && !recovery.canReusePartialData(snapshot.validators, resolved.validators)) {
                effectiveCommitted = emptyList()
                runCatching { tempFile.delete() }
            }

            updateTask(taskId, generation) {
                it.copy(
                    finalUrl = resolved.finalUrl,
                    fileName = if (it.committedRanges.isEmpty()) resolved.fileName else it.fileName,
                    mimeType = resolved.mimeType,
                    totalBytes = resolved.contentLength,
                    supportsRanges = resolved.supportsRanges,
                    validators = resolved.validators,
                    committedRanges = effectiveCommitted,
                    negotiatedProtocol = resolved.negotiatedProtocol,
                    resolveDurationMs = resolved.resolveDurationMs,
                    tempFilePath = tempFile.absolutePath,
                    state = DownloadState.DOWNLOADING,
                    updatedAtMs = System.currentTimeMillis()
                )
            }

            val learnedWorkers = learn?.suggestWorkers(
                url = resolved.finalUrl,
                network = config.networkCategoryProvider(),
                totalBytes = resolved.contentLength,
                transport = snapshot.transport
            )

            val scheduleResult = FluxStorageSession(tempFile).use { storage ->
                scheduler.download(
                    taskTag = tag,
                    resource = resolved,
                    storage = storage,
                    existingCommitted = effectiveCommitted,
                    headers = taskHeaders,
                    mode = snapshot.adaptiveMode,
                    learnedWorkers = learnedWorkers,
                    speedLimitBps = config.globalSpeedLimitBps,
                    bench = bench,
                    isGenerationCurrent = isGenCurrent,
                    onProgress = { progress ->
                        if (isGenCurrent()) {
                            updateTask(taskId, generation) { t ->
                                t.copy(
                                    receivedBytes = progress.receivedBytes,
                                    writtenBytes = progress.writtenBytes,
                                    committedRanges = progress.committedRanges,
                                    activeWorkers = progress.activeWorkers,
                                    currentSpeedBps = progress.currentSpeedBps,
                                    peakSpeedBps = maxOf(t.peakSpeedBps, progress.peakSpeedBps),
                                    etaSeconds = progress.etaSeconds,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                    },
                    onCheckpoint = { ranges, durableBytes ->
                        if (isGenCurrent()) {
                            stateMutex.withLock {
                                val current = tasksFlow.value[taskId] ?: return@withLock
                                if (current.generation != generation) return@withLock
                                val updated = current.copy(
                                    committedRanges = ranges,
                                    checkpointedBytes = durableBytes,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                                tasksFlow.update { it + (taskId to updated) }
                                repository.upsert(updated)
                            }
                        }
                    }
                )
            }

            bench.onTransferFinished()

            when (scheduleResult) {
                is FluxScheduler.ScheduleResult.Completed -> {
                    if (!isGenCurrent()) return
                    transition(taskId, DownloadState.VERIFYING, generation) {
                        it.copy(activeWorkers = 0, currentSpeedBps = 0L)
                    }
                    val verifyStartNs = clockNanos()
                    val currentTask = tasksFlow.value[taskId] ?: return
                    val verification = FluxStorageSession.verifyFile(
                        file = tempFile,
                        committedRanges = scheduleResult.committedRanges,
                        expectedLength = resolved.contentLength,
                        expectedSha256 = currentTask.expectedSha256
                    )
                    val verifyMs = ((clockNanos() - verifyStartNs) / 1_000_000L).coerceAtLeast(0L)
                    bench.onVerifyFinished(verifyMs)

                    if (!verification.matchesExpected) {
                        failTask(taskId, generation, "SHA-256 verification failed", bench)
                        return
                    }

                    transition(taskId, DownloadState.PUBLISHING, generation) {
                        it.copy(verifiedBytes = verification.verifiedBytes, verifyDurationMs = verifyMs)
                    }
                    val publishStartNs = clockNanos()
                    val finalUri = publisher.publish(tasksFlow.value[taskId] ?: currentTask, tempFile)
                    val publishMs = ((clockNanos() - publishStartNs) / 1_000_000L).coerceAtLeast(0L)
                    bench.onPublishFinished(publishMs)

                    // Only delete temp file AFTER publication succeeds
                    runCatching { tempFile.delete() }

                    val record = bench.finish(verification.verifiedBytes, DownloadState.COMPLETED)
                    updateTask(taskId, generation) {
                        it.copy(
                            state = DownloadState.COMPLETED,
                            destinationUri = finalUri,
                            writtenBytes = verification.verifiedBytes,
                            checkpointedBytes = verification.verifiedBytes,
                            verifiedBytes = verification.verifiedBytes,
                            publishedBytes = verification.verifiedBytes,
                            averageSpeedBps = record.averageUsefulSpeedBps,
                            peakSpeedBps = maxOf(it.peakSpeedBps, record.peakSpeedBps),
                            ttfbMs = record.ttfbMs,
                            transferDurationMs = record.activeTransferDurationMs,
                            publishDurationMs = publishMs,
                            etaSeconds = 0L,
                            activeWorkers = 0,
                            currentSpeedBps = 0L,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                    repository.saveBenchmark(record)
                    benchmarksFlow.update { (listOf(record) + it).take(50) }
                    ephemeralHeaders.remove(taskId)

                    learn?.record(
                        TransferObservation(
                            url = resolved.finalUrl,
                            network = config.networkCategoryProvider(),
                            totalBytes = verification.verifiedBytes,
                            transport = snapshot.transport,
                            workersUsed = record.workerCountHistory.lastOrNull() ?: 1,
                            chunkSizeBytes = 1_048_576L,
                            throughputBps = record.averageUsefulSpeedBps,
                            initLatencyMs = record.ttfbMs ?: record.resolveDurationMs,
                            durationMs = record.totalElapsedDurationMs,
                            retryCount = record.retryCount,
                            completedCleanly = true,
                            throttled = scheduleResult.throttled,
                            rangeReliable = resolved.supportsRanges
                        )
                    )
                }

                is FluxScheduler.ScheduleResult.Failed -> {
                    val err = scheduleResult.error
                    if (err.retryable && config.autoRetry && recovery.shouldRetry(snapshot.retryCount) && isGenCurrent()) {
                        bench.onRetry()
                        val delayMs = recovery.nextRetryDelayMs(snapshot.retryCount)
                        transition(taskId, DownloadState.RETRY_WAIT, generation) {
                            it.copy(
                                retryCount = it.retryCount + 1,
                                lastError = err.message,
                                activeWorkers = 0,
                                currentSpeedBps = 0L
                            )
                        }
                        delay(delayMs)
                        if (isGenCurrent()) {
                            executeTask(taskId, generation)
                        }
                    } else {
                        failTask(taskId, generation, err.message, bench)
                    }
                }

                is FluxScheduler.ScheduleResult.FallbackToSingleStream -> {
                    failTask(taskId, generation, scheduleResult.reason, bench)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isGenCurrent()) {
                failTask(taskId, generation, e.message ?: "Download failed", bench)
            }
        }
    }

    private suspend fun failTask(taskId: String, generation: Long, message: String, bench: FluxBenchSession) {
        val current = tasksFlow.value[taskId] ?: return
        if (current.generation != generation) return
        val record = bench.finish(current.verifiedBytes, DownloadState.FAILED)
        updateTask(taskId, generation) {
            it.copy(
                state = DownloadState.FAILED,
                lastError = message,
                activeWorkers = 0,
                currentSpeedBps = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
        }
        repository.saveBenchmark(record)
        benchmarksFlow.update { (listOf(record) + it).take(50) }
    }

    private suspend fun transition(
        taskId: String,
        target: DownloadState,
        expectedGeneration: Long? = null,
        transform: (DownloadTask) -> DownloadTask = { it }
    ) {
        stateMutex.withLock {
            val current = tasksFlow.value[taskId] ?: return
            if (expectedGeneration != null && current.generation != expectedGeneration) return
            if (!DownloadStateTransitions.canTransition(current.state, target)) return
            val updated = transform(current).copy(state = target, updatedAtMs = System.currentTimeMillis())
            tasksFlow.update { it + (taskId to updated) }
            repository.upsert(updated)
        }
    }

    private suspend fun updateTask(
        taskId: String,
        expectedGeneration: Long,
        transform: (DownloadTask) -> DownloadTask
    ) {
        stateMutex.withLock {
            val current = tasksFlow.value[taskId] ?: return
            if (current.generation != expectedGeneration) return
            val updated = transform(current)
            tasksFlow.update { it + (taskId to updated) }
            if (updated.state.isTerminal) {
                repository.upsert(updated)
            }
        }
    }

    private fun sanitizeRequestHeaders(raw: Map<String, String>): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val clean = LinkedHashMap<String, String>(raw.size)
        raw.forEach { (key, value) ->
            val cleanKey = key.trim()
            val cleanVal = value.trim()
            val validKey = cleanKey.isNotEmpty() && cleanKey.none { it == '\r' || it == '\n' || it == ':' }
            val validVal = cleanVal.isNotEmpty() && cleanVal.none { it == '\r' || it == '\n' }
            if (validKey && validVal) {
                clean[cleanKey] = cleanVal
            }
        }
        return clean
    }
}
