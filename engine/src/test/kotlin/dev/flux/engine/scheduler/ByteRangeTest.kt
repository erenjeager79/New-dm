package dev.flux.engine.scheduler

import dev.flux.engine.model.ByteRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ByteRangeTest {

    @Test
    fun httpRangeHeaderUsesInclusiveEnd() {
        assertEquals("bytes=0-0", ByteRange(0L, 1L).toHttpRangeHeader())
        assertEquals("bytes=100-199", ByteRange(100L, 200L).toHttpRangeHeader())
    }

    @Test
    fun supports64BitOffsetsAboveFourGigabytes() {
        val fiveGiB = 5L * 1024L * 1024L * 1024L
        val range = ByteRange(fiveGiB, fiveGiB + 1024L)
        assertEquals(1024L, range.length)
        assertEquals("bytes=$fiveGiB-${fiveGiB + 1023L}", range.toHttpRangeHeader())
        assertTrue(ByteRange.coversFully(listOf(ByteRange(0L, fiveGiB), range), fiveGiB + 1024L))
    }

    @Test
    fun normalizeMergesOverlappingAndAdjacentRanges() {
        val normalized = ByteRange.normalize(
            listOf(
                ByteRange(50L, 100L),
                ByteRange(0L, 25L),
                ByteRange(25L, 60L),
                ByteRange(200L, 250L)
            )
        )
        assertEquals(listOf(ByteRange(0L, 100L), ByteRange(200L, 250L)), normalized)
        assertEquals(150L, ByteRange.totalBytes(normalized))
    }

    @Test
    fun missingRangesDetectsExactGaps() {
        val committed = listOf(ByteRange(10L, 30L), ByteRange(50L, 80L))
        val missing = ByteRange.missingRanges(committed, 100L)
        assertEquals(
            listOf(ByteRange(0L, 10L), ByteRange(30L, 50L), ByteRange(80L, 100L)),
            missing
        )
        assertFalse(ByteRange.coversFully(committed, 100L))
    }

    @Test
    fun zeroByteFileIsAlwaysCovered() {
        assertTrue(ByteRange.coversFully(emptyList(), 0L))
        assertTrue(ByteRange.missingRanges(emptyList(), 0L).isEmpty())
    }
}
