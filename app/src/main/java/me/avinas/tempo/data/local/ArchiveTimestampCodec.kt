package me.avinas.tempo.data.local

import java.nio.ByteBuffer

/**
 * Delta-encoded timestamp blob codec for `scrobbles_archive.timestamps_blob`.
 *
 * Wire format (big-endian): Long base timestamp in milliseconds, Int count,
 * then count-1 signed Int deltas in whole seconds. Empty lists use an empty blob.
 * The legacy format intentionally truncates sub-second deltas.
 */
object ArchiveTimestampCodec {
    private const val HEADER_BYTES = 12
    private const val DELTA_BYTES = 4

    /** Reject unrepresentable or descending timestamps before writing a corrupt blob. */
    fun compress(timestamps: List<Long>): ByteArray {
        if (timestamps.isEmpty()) return ByteArray(0)
        val size = HEADER_BYTES + (timestamps.size - 1L) * DELTA_BYTES
        require(size <= Int.MAX_VALUE) { "Archive timestamp blob is too large" }
        val buffer = ByteBuffer.allocate(size.toInt())
        val iterator = timestamps.iterator()
        var previous = iterator.next()
        buffer.putLong(previous)
        buffer.putInt(timestamps.size)
        while (iterator.hasNext()) {
            val timestamp = iterator.next()
            require(timestamp >= previous) { "Archive timestamps must be sorted" }
            val delta = Math.subtractExact(timestamp, previous) / 1000L
            require(delta <= Int.MAX_VALUE) { "Archive timestamp gap exceeds the legacy format" }
            buffer.putInt(delta.toInt())
            previous = timestamp
        }
        return buffer.array()
    }

    /**
     * Decode a legacy blob. Invalid headers, negative deltas and arithmetic
     * overflow return empty; valid extreme dates are not rejected. Trailing
     * bytes remain tolerated for compatibility with the previous decoder.
     */
    fun decompress(blob: ByteArray): List<Long> {
        if (blob.size < HEADER_BYTES) return emptyList()
        val buffer = ByteBuffer.wrap(blob)
        val baseTimestamp = buffer.long
        val count = buffer.int
        if (count <= 0 || count - 1 > (blob.size - HEADER_BYTES) / DELTA_BYTES) return emptyList()
        if (count == 1) return listOf(baseTimestamp)
        val timestamps = ArrayList<Long>(count)
        var current = baseTimestamp
        timestamps.add(current)
        repeat(count - 1) {
            val deltaSec = buffer.int
            if (deltaSec < 0) return emptyList()
            val deltaMs = deltaSec * 1000L
            if (current > Long.MAX_VALUE - deltaMs) return emptyList()
            current += deltaMs
            timestamps.add(current)
        }
        return timestamps
    }
}
