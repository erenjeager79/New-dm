package dev.flux.engine.model

/**
 * Authoritative lifecycle states required by Flux Engine V5.0 Section 05.
 */
enum class DownloadState {
    CREATED,
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    PAUSING,
    PAUSED,
    WAITING_FOR_NETWORK,
    WAITING_FOR_STORAGE,
    WAITING_FOR_PERMISSION,
    RETRY_WAIT,
    VERIFYING,
    PUBLISHING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED

    val isActive: Boolean
        get() = this == RESOLVING || this == DOWNLOADING || this == VERIFYING || this == PUBLISHING
}

/**
 * Valid transitions for the authoritative single-writer state machine.
 */
object DownloadStateTransitions {
    private val allowed: Map<DownloadState, Set<DownloadState>> = mapOf(
        DownloadState.CREATED to setOf(
            DownloadState.QUEUED,
            DownloadState.CANCELLED,
            DownloadState.FAILED
        ),
        DownloadState.QUEUED to setOf(
            DownloadState.RESOLVING,
            DownloadState.PAUSED,
            DownloadState.WAITING_FOR_NETWORK,
            DownloadState.WAITING_FOR_STORAGE,
            DownloadState.WAITING_FOR_PERMISSION,
            DownloadState.CANCELLED,
            DownloadState.FAILED
        ),
        DownloadState.RESOLVING to setOf(
            DownloadState.DOWNLOADING,
            DownloadState.VERIFYING,
            DownloadState.PAUSING,
            DownloadState.PAUSED,
            DownloadState.WAITING_FOR_NETWORK,
            DownloadState.WAITING_FOR_STORAGE,
            DownloadState.RETRY_WAIT,
            DownloadState.FAILED,
            DownloadState.CANCELLED
        ),
        DownloadState.DOWNLOADING to setOf(
            DownloadState.VERIFYING,
            DownloadState.PAUSING,
            DownloadState.PAUSED,
            DownloadState.WAITING_FOR_NETWORK,
            DownloadState.WAITING_FOR_STORAGE,
            DownloadState.WAITING_FOR_PERMISSION,
            DownloadState.RETRY_WAIT,
            DownloadState.FAILED,
            DownloadState.CANCELLED
        ),
        DownloadState.PAUSING to setOf(
            DownloadState.PAUSED,
            DownloadState.VERIFYING,
            DownloadState.CANCELLED,
            DownloadState.FAILED
        ),
        DownloadState.PAUSED to setOf(
            DownloadState.QUEUED,
            DownloadState.RESOLVING,
            DownloadState.PUBLISHING,
            DownloadState.CANCELLED
        ),
        DownloadState.WAITING_FOR_NETWORK to setOf(
            DownloadState.QUEUED,
            DownloadState.RESOLVING,
            DownloadState.PAUSED,
            DownloadState.CANCELLED
        ),
        DownloadState.WAITING_FOR_STORAGE to setOf(
            DownloadState.QUEUED,
            DownloadState.RESOLVING,
            DownloadState.PUBLISHING,
            DownloadState.PAUSED,
            DownloadState.CANCELLED
        ),
        DownloadState.WAITING_FOR_PERMISSION to setOf(
            DownloadState.QUEUED,
            DownloadState.PUBLISHING,
            DownloadState.PAUSED,
            DownloadState.CANCELLED
        ),
        DownloadState.RETRY_WAIT to setOf(
            DownloadState.QUEUED,
            DownloadState.RESOLVING,
            DownloadState.PAUSED,
            DownloadState.CANCELLED,
            DownloadState.FAILED
        ),
        DownloadState.VERIFYING to setOf(
            DownloadState.PUBLISHING,
            DownloadState.FAILED,
            DownloadState.CANCELLED,
            DownloadState.WAITING_FOR_PERMISSION,
            DownloadState.WAITING_FOR_STORAGE
        ),
        DownloadState.PUBLISHING to setOf(
            DownloadState.COMPLETED,
            DownloadState.WAITING_FOR_STORAGE,
            DownloadState.WAITING_FOR_PERMISSION,
            DownloadState.FAILED,
            DownloadState.CANCELLED
        ),
        DownloadState.FAILED to setOf(
            DownloadState.QUEUED,
            DownloadState.CANCELLED
        ),
        DownloadState.CANCELLED to setOf(
            DownloadState.QUEUED
        ),
        DownloadState.COMPLETED to setOf(
            DownloadState.QUEUED
        )
    )

    fun canTransition(from: DownloadState, to: DownloadState): Boolean {
        if (from == to) return true
        return allowed[from]?.contains(to) == true
    }
}

/**
 * Half-open byte range: [startInclusive, endExclusive).
 * All offsets and lengths strictly use 64-bit Long to safely support files > 4 GiB.
 */
data class ByteRange(
    val startInclusive: Long,
    val endExclusive: Long
) {
    init {
        require(startInclusive >= 0L) { "startInclusive must be >= 0, got $startInclusive" }
        require(endExclusive >= startInclusive) {
            "endExclusive ($endExclusive) must be >= startInclusive ($startInclusive)"
        }
    }

    val length: Long
        get() = endExclusive - startInclusive

    val isEmpty: Boolean
        get() = startInclusive == endExclusive

    val endInclusive: Long
        get() {
            require(!isEmpty) { "Empty range has no inclusive end" }
            return endExclusive - 1L
        }

    fun toHttpRangeHeader(): String {
        require(!isEmpty) { "Cannot format empty ByteRange as HTTP Range header" }
        return "bytes=$startInclusive-$endInclusive"
    }

    fun overlaps(other: ByteRange): Boolean {
        if (isEmpty || other.isEmpty) return false
        return startInclusive < other.endExclusive && other.startInclusive < endExclusive
    }

    companion object {
        /**
         * Sorts and merges adjacent or overlapping half-open ranges into canonical non-overlapping form.
         */
        fun normalize(ranges: List<ByteRange>): List<ByteRange> {
            val nonEmpty = ranges.filterNot { it.isEmpty }.sortedWith(
                compareBy<ByteRange> { it.startInclusive }.thenBy { it.endExclusive }
            )
            if (nonEmpty.isEmpty()) return emptyList()
            val merged = mutableListOf<ByteRange>()
            var current = nonEmpty.first()
            for (i in 1 until nonEmpty.size) {
                val next = nonEmpty[i]
                if (next.startInclusive <= current.endExclusive) {
                    val maxEnd = maxOf(current.endExclusive, next.endExclusive)
                    current = ByteRange(current.startInclusive, maxEnd)
                } else {
                    merged.add(current)
                    current = next
                }
            }
            merged.add(current)
            return merged
        }

        fun totalBytes(ranges: List<ByteRange>): Long =
            normalize(ranges).sumOf { it.length }

        fun coversFully(ranges: List<ByteRange>, totalLength: Long): Boolean {
            require(totalLength >= 0L) { "totalLength must be >= 0" }
            if (totalLength == 0L) return true
            val normalized = normalize(ranges)
            return normalized.size == 1 &&
                normalized[0].startInclusive == 0L &&
                normalized[0].endExclusive == totalLength
        }

        fun missingRanges(committed: List<ByteRange>, totalLength: Long): List<ByteRange> {
            require(totalLength >= 0L) { "totalLength must be >= 0" }
            if (totalLength == 0L) return emptyList()
            val normalized = normalize(committed)
            val missing = mutableListOf<ByteRange>()
            var cursor = 0L
            for (range in normalized) {
                val clampedStart = range.startInclusive.coerceIn(0L, totalLength)
                val clampedEnd = range.endExclusive.coerceIn(0L, totalLength)
                if (clampedStart > cursor) {
                    missing.add(ByteRange(cursor, clampedStart))
                }
                cursor = maxOf(cursor, clampedEnd)
                if (cursor >= totalLength) break
            }
            if (cursor < totalLength) {
                missing.add(ByteRange(cursor, totalLength))
            }
            return missing
        }
    }
}

enum class AdaptiveMode(val fixedWorkers: Int?) {
    AUTO(null),
    W1(1),
    W2(2),
    W4(4),
    W8(8),
    W16(16)
}

enum class TransportKind {
    OKHTTP,
    CRONET
}

enum class NetworkCategory {
    WIFI,
    CELLULAR,
    ETHERNET,
    UNKNOWN
}

enum class FileSizeCategory {
    TINY,      // < 1 MiB
    SMALL,     // 1 MiB .. < 10 MiB
    MEDIUM,    // 10 MiB .. < 100 MiB
    LARGE,     // 100 MiB .. < 1 GiB
    HUGE;      // >= 1 GiB

    companion object {
        fun fromBytes(bytes: Long?): FileSizeCategory = when {
            bytes == null || bytes < 1_048_576L -> TINY
            bytes < 10_485_760L -> SMALL
            bytes < 104_857_600L -> MEDIUM
            bytes < 1_073_741_824L -> LARGE
            else -> HUGE
        }
    }
}

data class ResourceValidators(
    val eTag: String? = null,
    val lastModified: String? = null,
    val contentLength: Long? = null
) {
    /**
     * Strong ETag takes priority. Weak ETags (W/"...") are not safe for byte-range splicing.
     */
    val hasStrongETag: Boolean
        get() = !eTag.isNullOrBlank() && !eTag.trim().startsWith("W/", ignoreCase = true)

    val canSafelyResume: Boolean
        get() = hasStrongETag || (!lastModified.isNullOrBlank() && contentLength != null && contentLength > 0L)

    fun matches(other: ResourceValidators): Boolean {
        if (this.hasStrongETag && other.hasStrongETag) {
            return this.eTag!!.trim() == other.eTag!!.trim()
        }
        if (this.contentLength != null && other.contentLength != null && this.contentLength != other.contentLength) {
            return false
        }
        if (!this.lastModified.isNullOrBlank() && !other.lastModified.isNullOrBlank()) {
            return this.lastModified.trim() == other.lastModified.trim()
        }
        return this.hasStrongETag && this.eTag == other.eTag
    }
}

data class ResolvedResource(
    val originalUrl: String,
    val finalUrl: String,
    val fileName: String,
    val mimeType: String?,
    val contentLength: Long?,
    val supportsRanges: Boolean,
    val validators: ResourceValidators,
    val negotiatedProtocol: String?,
    val resolveDurationMs: Long,
    val isHtmlPage: Boolean = false
)

sealed class EngineError(val message: String, val retryable: Boolean) {
    class Network(message: String, val retryAfterMs: Long? = null) : EngineError(message, retryable = true)
    class ServerThrottled(val statusCode: Int, val retryAfterMs: Long?) :
        EngineError("Server returned HTTP $statusCode", retryable = true)
    class ServerError(val statusCode: Int, message: String) :
        EngineError("Server error HTTP $statusCode: $message", retryable = statusCode in 500..599)
    class ResourceChanged(message: String) : EngineError(message, retryable = false)
    class InvalidResponse(message: String) : EngineError(message, retryable = false)
    class HtmlResponse(message: String) : EngineError(message, retryable = false)
    class IntegrityMismatch(message: String) : EngineError(message, retryable = false)
    class StorageError(message: String, retryable: Boolean = false) : EngineError(message, retryable)
    class PermissionError(message: String) : EngineError(message, retryable = false)
    class InvalidUrl(message: String) : EngineError(message, retryable = false)
    class StaleGeneration(message: String) : EngineError(message, retryable = false)
    class Cancelled : EngineError("Cancelled by user", retryable = false)
}

data class DownloadTask(
    val id: String,
    val url: String,
    val finalUrl: String? = null,
    val fileName: String,
    val mimeType: String? = null,
    val tempFilePath: String? = null,
    val destinationUri: String? = null,
    val expectedSha256: String? = null,
    val state: DownloadState = DownloadState.CREATED,
    val generation: Long = 1L,
    val totalBytes: Long? = null,
    val receivedBytes: Long = 0L,
    val writtenBytes: Long = 0L,
    val checkpointedBytes: Long = 0L,
    val verifiedBytes: Long = 0L,
    val publishedBytes: Long = 0L,
    val committedRanges: List<ByteRange> = emptyList(),
    val supportsRanges: Boolean = false,
    val validators: ResourceValidators = ResourceValidators(),
    val activeWorkers: Int = 0,
    val currentSpeedBps: Long = 0L,
    val averageSpeedBps: Long = 0L,
    val peakSpeedBps: Long = 0L,
    val etaSeconds: Long? = null,
    val retryCount: Int = 0,
    val adaptiveMode: AdaptiveMode = AdaptiveMode.AUTO,
    val transport: TransportKind = TransportKind.OKHTTP,
    val negotiatedProtocol: String? = null,
    val lastError: String? = null,
    val ttfbMs: Long? = null,
    val resolveDurationMs: Long? = null,
    val transferDurationMs: Long? = null,
    val verifyDurationMs: Long? = null,
    val publishDurationMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs
) {
    val progressFraction: Float?
        get() {
            val total = totalBytes ?: return null
            if (total == 0L) return if (state == DownloadState.COMPLETED) 1f else 0f
            return (writtenBytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        }
}
