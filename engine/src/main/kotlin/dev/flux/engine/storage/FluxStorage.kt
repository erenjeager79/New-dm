package dev.flux.engine.storage

import dev.flux.engine.model.ByteRange
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class VerificationResult(
    val verifiedBytes: Long,
    val computedSha256: String,
    val matchesExpected: Boolean
)

/**
 * Positional [FileChannel] storage engine (Section 10).
 * - Uses 64-bit offsets safely for files > 4 GiB.
 * - Handles partial channel writes in a loop.
 * - Separates written bytes from durably fsync'd bytes (`force(false)`).
 * - Validates complete range coverage, expected length, and optional SHA-256 before publication.
 */
class FluxStorageSession(
    val tempFile: File
) : Closeable {

    private val lock = ReentrantLock()
    private val raf: RandomAccessFile
    private val channel: FileChannel

    @Volatile
    private var closed = false

    init {
        tempFile.parentFile?.mkdirs()
        raf = RandomAccessFile(tempFile, "rw")
        channel = raf.channel
    }

    /**
     * Writes [length] bytes from [buffer] starting at [fileOffset], looping until all bytes are written.
     */
    fun writeAt(fileOffset: Long, buffer: ByteArray, length: Int) {
        require(fileOffset >= 0L) { "fileOffset must be >= 0" }
        require(length >= 0 && length <= buffer.size) { "Invalid write length $length" }
        if (length == 0) return

        val byteBuffer = ByteBuffer.wrap(buffer, 0, length)
        var position = fileOffset
        while (byteBuffer.hasRemaining()) {
            if (closed) throw IOException("Storage session already closed")
            val written = channel.write(byteBuffer, position)
            if (written <= 0) {
                throw IOException("FileChannel.write made no progress at offset $position")
            }
            position += written
        }
    }

    fun truncate(size: Long) {
        require(size >= 0L) { "size must be >= 0" }
        lock.withLock {
            if (closed) throw IOException("Storage session already closed")
            channel.truncate(size)
        }
    }

    fun currentLength(): Long = lock.withLock {
        if (closed) throw IOException("Storage session already closed")
        channel.size()
    }

    /**
     * Flushes dirty OS pages for file contents before Room checkpoints are committed.
     */
    fun forceCheckpoint() {
        lock.withLock {
            if (!closed) {
                channel.force(false)
            }
        }
    }

    override fun close() {
        lock.withLock {
            if (!closed) {
                closed = true
                runCatching { channel.close() }
                runCatching { raf.close() }
            }
        }
    }

    companion object {
        fun verifyFile(
            file: File,
            committedRanges: List<ByteRange>,
            expectedLength: Long?,
            expectedSha256: String?
        ): VerificationResult {
            if (!file.exists()) {
                throw IOException("Temporary file missing: ${file.name}")
            }
            val actualLength = file.length()
            if (expectedLength != null) {
                if (actualLength != expectedLength) {
                    throw IOException("Length mismatch: expected=$expectedLength actual=$actualLength")
                }
                if (!ByteRange.coversFully(committedRanges, expectedLength)) {
                    val missing = ByteRange.missingRanges(committedRanges, expectedLength)
                    throw IOException("Incomplete range coverage: missing=${missing.size} gap(s)")
                }
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var hashed = 0L
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                    hashed += read
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            val matches = expectedSha256.isNullOrBlank() || hex.equals(expectedSha256.trim(), ignoreCase = true)
            return VerificationResult(hashed, hex, matches)
        }

        fun hasUsableSpace(directory: File, requiredBytes: Long?, safetyMarginBytes: Long = 16L * 1024L * 1024L): Boolean {
            if (requiredBytes == null) return true
            val target = if (directory.exists()) directory else directory.parentFile ?: directory
            val usable = target.usableSpace
            return usable >= requiredBytes + safetyMarginBytes
        }
    }
}
