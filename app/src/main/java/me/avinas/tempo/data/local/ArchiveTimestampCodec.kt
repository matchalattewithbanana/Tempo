package me.avinas.tempo.data.local

import java.nio.ByteBuffer

/**
 * Legacy: base millisecond timestamp, positive count, then signed Int second deltas.
 * V2: base timestamp, negative format marker, positive count, then absolute Long timestamps.
 * Whole-second deltas still use the compact legacy format when exactly representable.
 */
object ArchiveTimestampCodec {
    private const val HEADER_BYTES = 12
    private const val V2_HEADER_BYTES = 16
    private const val V2_MARKER = -0x41524332
    private const val MAX_LEGACY_DELTA_MS = Int.MAX_VALUE.toLong() * 1000L

    fun isVersion2(blob: ByteArray): Boolean =
        blob.size >= HEADER_BYTES && ByteBuffer.wrap(blob).getInt(8) == V2_MARKER

    fun compress(timestamps: List<Long>): ByteArray {
        if (timestamps.isEmpty()) return ByteArray(0)
        val first = timestamps.first()
        var previous = first
        var compact = true
        val scan = timestamps.iterator()
        scan.next()
        while (scan.hasNext()) {
            val timestamp = scan.next()
            require(timestamp >= previous) { "Archive timestamps must be sorted" }
            if (compact) {
                val delta = timestamp - previous
                if (delta < 0L || delta > MAX_LEGACY_DELTA_MS ||
                    delta % 1000L != 0L
                ) {
                    compact = false
                }
            }
            previous = timestamp
        }
        val size = (if (compact) HEADER_BYTES else V2_HEADER_BYTES) +
            (timestamps.size - 1L) * (if (compact) 4 else 8)
        require(size <= Int.MAX_VALUE) { "Archive timestamp blob is too large" }
        val buffer = ByteBuffer.allocate(size.toInt()).putLong(first)
        if (!compact) buffer.putInt(V2_MARKER)
        buffer.putInt(timestamps.size)
        val values = timestamps.iterator()
        previous = values.next()
        while (values.hasNext()) {
            val timestamp = values.next()
            if (compact) {
                buffer.putInt(((timestamp - previous) / 1000L).toInt())
            } else {
                buffer.putLong(timestamp)
            }
            previous = timestamp
        }
        return buffer.array()
    }

    /** Legacy trailing bytes remain tolerated; V2 requires an exact payload length. */
    fun decompress(blob: ByteArray): List<Long> {
        if (blob.size < HEADER_BYTES) return emptyList()
        val buffer = ByteBuffer.wrap(blob)
        val baseTimestamp = buffer.long
        val marker = buffer.int
        val v2 = marker == V2_MARKER
        if (v2 && blob.size < V2_HEADER_BYTES) return emptyList()
        val count = if (v2) buffer.int else marker
        if (count <= 0) return emptyList()
        val requiredBytes = (count - 1L) * (if (v2) 8 else 4)
        if (requiredBytes > buffer.remaining() ||
            (v2 && requiredBytes != buffer.remaining().toLong())
        ) {
            return emptyList()
        }
        val timestamps = ArrayList<Long>(count)
        var current = baseTimestamp
        timestamps.add(current)
        repeat(count - 1) {
            if (v2) {
                val next = buffer.long
                if (next < current) return emptyList()
                current = next
            } else {
                val deltaSec = buffer.int
                if (deltaSec < 0) return emptyList()
                val deltaMs = deltaSec * 1000L
                if (current > Long.MAX_VALUE - deltaMs) return emptyList()
                current += deltaMs
            }
            timestamps.add(current)
        }
        return timestamps
    }
}
