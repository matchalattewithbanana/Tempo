package me.avinas.tempo.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round-trip tests for the delta-encoded timestamp blob codec used by
 * `scrobbles_archive.timestamps_blob`. The format is load-bearing: blobs
 * written by older app versions (and by backups) must decode identically.
 */
class ArchiveTimestampCodecTest {
    @Test
    fun `empty list compresses to empty blob`() {
        val blob = ArchiveTimestampCodec.compress(emptyList())
        assertEquals(0, blob.size)
        assertTrue(ArchiveTimestampCodec.decompress(blob).isEmpty())
    }

    @Test
    fun `single timestamp round trips`() {
        val timestamps = listOf(1_700_000_000_000L)
        val decoded = ArchiveTimestampCodec.decompress(ArchiveTimestampCodec.compress(timestamps))
        assertEquals(timestamps, decoded)
    }

    @Test
    fun `multiple timestamps round trip exactly`() {
        val timestamps =
            listOf(
                1_600_000_000_000L,
                1_600_000_060_000L, // +60s
                1_600_000_120_000L, // +60s
                1_600_003_720_000L // +1h
            )
        val decoded = ArchiveTimestampCodec.decompress(ArchiveTimestampCodec.compress(timestamps))
        assertEquals(timestamps, decoded)
    }

    @Test
    fun `large gaps round trip`() {
        // Multi-year gaps exercise the Int delta range (seconds)
        val timestamps =
            listOf(
                1_000_000_000_000L,
                1_000_000_000_000L + 5L * 365 * 24 * 3600 * 1000
            )
        val decoded = ArchiveTimestampCodec.decompress(ArchiveTimestampCodec.compress(timestamps))
        assertEquals(timestamps, decoded)
    }

    @Test
    fun `sub-second deltas round trip losslessly`() {
        val timestamps = listOf(1_000_000_000_000L, 1_000_000_000_500L)
        val encoded = ArchiveTimestampCodec.compress(timestamps)
        assertTrue(ArchiveTimestampCodec.isVersion2(encoded))
        assertEquals(timestamps, ArchiveTimestampCodec.decompress(encoded))
    }

    @Test
    fun `legacy compact bytes remain unchanged`() {
        val timestamps = listOf(1000L, 2000L, 3000L)
        val legacy = blob(1000L, 3, 1, 1)
        assertTrue(legacy.contentEquals(ArchiveTimestampCodec.compress(timestamps)))
        assertEquals(timestamps, ArchiveTimestampCodec.decompress(legacy))
    }

    @Test
    fun `v2 rejects malformed counts trailing bytes and descending timestamps`() {
        val encoded = ArchiveTimestampCodec.compress(listOf(1000L, 1500L))
        assertTrue(ArchiveTimestampCodec.decompress(encoded + byteArrayOf(0)).isEmpty())
        assertTrue(
            ArchiveTimestampCodec.decompress(
                encoded.copyOf().also {
                    java.nio.ByteBuffer.wrap(it).putInt(12, Int.MAX_VALUE)
                }
            ).isEmpty()
        )
        assertTrue(
            ArchiveTimestampCodec.decompress(
                encoded.copyOf().also {
                    java.nio.ByteBuffer.wrap(it).putLong(16, 999L)
                }
            ).isEmpty()
        )
        assertTrue(ArchiveTimestampCodec.decompress(encoded.copyOf(15)).isEmpty())
    }

    @Test
    fun `truncated blob degrades to empty list`() {
        val blob =
            ArchiveTimestampCodec.compress(
                listOf(1_000_000_000_000L, 1_000_000_060_000L, 1_000_000_120_000L)
            )
        val truncated = blob.copyOfRange(0, blob.size - 3)
        assertTrue(ArchiveTimestampCodec.decompress(truncated).isEmpty())
    }

    @Test
    fun `garbage blob degrades to empty list`() {
        assertTrue(ArchiveTimestampCodec.decompress(byteArrayOf(1, 2, 3)).isEmpty())
    }

    // Forged-blob hardening. Blobs also arrive inside user-supplied backup files, so a
    // hostile `count` / `delta` / base timestamp must be rejected, not trusted.

    private fun blob(baseTimestamp: Long, count: Int, vararg deltas: Int): ByteArray {
        val buffer = java.nio.ByteBuffer.allocate(12 + deltas.size * 4)
        buffer.putLong(baseTimestamp)
        buffer.putInt(count)
        deltas.forEach { buffer.putInt(it) }
        return buffer.array()
    }

    @Test
    fun `count larger than the payload is rejected without allocating it`() {
        // A 12-byte blob claiming Int.MAX_VALUE timestamps used to size the result list from
        // the header alone. The guard must reject it before the first allocation.
        val forged = blob(1_700_000_000_000L, Int.MAX_VALUE)
        assertTrue(ArchiveTimestampCodec.decompress(forged).isEmpty())
    }

    @Test
    fun `count exceeding the available deltas is rejected`() {
        // 2 deltas present, header claims 4.
        val forged = blob(1_700_000_000_000L, count = 4, 60, 60)
        assertTrue(ArchiveTimestampCodec.decompress(forged).isEmpty())
    }

    @Test
    fun `negative delta is rejected`() {
        // compress() always sorts ascending, so a negative delta can only come from tampering.
        val forged = blob(1_700_000_000_000L, count = 2, -86_400)
        assertTrue(ArchiveTimestampCodec.decompress(forged).isEmpty())
    }

    @Test
    fun `nonpositive counts and timestamp overflow are rejected`() {
        assertTrue(ArchiveTimestampCodec.decompress(blob(1000L, 0)).isEmpty())
        assertTrue(ArchiveTimestampCodec.decompress(blob(1000L, -1)).isEmpty())
        assertTrue(ArchiveTimestampCodec.decompress(blob(Long.MAX_VALUE, 2, 1)).isEmpty())
    }

    @Test
    fun `encoder refuses descending timestamps and supports extreme gaps`() {
        assertTrue(runCatching { ArchiveTimestampCodec.compress(listOf(1000L, 999L)) }.isFailure)
        for (timestamps in listOf(
            listOf(Long.MIN_VALUE, Long.MAX_VALUE),
            listOf(0L, (Int.MAX_VALUE.toLong() + 1) * 1000)
        )) {
            val encoded = ArchiveTimestampCodec.compress(timestamps)
            assertTrue(ArchiveTimestampCodec.isVersion2(encoded))
            assertEquals(timestamps, ArchiveTimestampCodec.decompress(encoded))
        }
    }

    @Test
    fun `maximum representable delta and legacy trailing bytes remain readable`() {
        assertEquals(
            listOf(Long.MIN_VALUE, Long.MIN_VALUE + Int.MAX_VALUE.toLong() * 1000),
            ArchiveTimestampCodec.decompress(blob(Long.MIN_VALUE, 2, Int.MAX_VALUE))
        )
        assertEquals(listOf(123L), ArchiveTimestampCodec.decompress(blob(123L, 1) + byteArrayOf(0)))
    }

    @Test
    fun `implausible timestamps are preserved rather than rejected`() {
        // Deliberate: the codec does no magnitude checking. A clock-skew or date-range guard
        // would reject a valid archive written by a device whose clock was wrong, and callers
        // persist the empty result - so a bad guard destroys real history. It also buys nothing
        // against a forger, who can simply pick plausible timestamps.
        val farFuture = blob(1_700_000_000_000L, count = 2, 1_000_000_000)
        assertEquals(2, ArchiveTimestampCodec.decompress(farFuture).size)

        val ancient = blob(1L, count = 1)
        assertEquals(listOf(1L), ArchiveTimestampCodec.decompress(ancient))
    }
}
