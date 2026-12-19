package dev.flux.engine.storage

import java.util.concurrent.ArrayBlockingQueue

/**
 * Bounded reusable byte-array buffer pool (Section 10).
 * Keeps allocations and GC pressure flat across parallel transfer workers.
 */
class FluxBufferPool(
    val bufferSizeBytes: Int = DEFAULT_BUFFER_SIZE,
    maxBuffers: Int = 32
) {
    init {
        require(bufferSizeBytes in MIN_BUFFER_SIZE..MAX_BUFFER_SIZE) {
            "Buffer size must be in $MIN_BUFFER_SIZE..$MAX_BUFFER_SIZE bytes, got $bufferSizeBytes"
        }
        require(maxBuffers > 0) { "maxBuffers must be > 0" }
    }

    private val pool = ArrayBlockingQueue<ByteArray>(maxBuffers)

    fun acquire(): ByteArray = pool.poll() ?: ByteArray(bufferSizeBytes)

    fun release(buffer: ByteArray) {
        if (buffer.size == bufferSizeBytes) {
            pool.offer(buffer)
        }
    }

    inline fun <T> useBuffer(block: (ByteArray) -> T): T {
        val buf = acquire()
        try {
            return block(buf)
        } finally {
            release(buf)
        }
    }

    fun clear() {
        pool.clear()
    }

    companion object {
        const val MIN_BUFFER_SIZE = 16 * 1024
        const val DEFAULT_BUFFER_SIZE = 64 * 1024
        const val MAX_BUFFER_SIZE = 512 * 1024
    }
}
