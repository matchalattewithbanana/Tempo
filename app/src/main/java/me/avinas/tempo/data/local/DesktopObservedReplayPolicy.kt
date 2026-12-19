package me.avinas.tempo.data.local

/**
 * Millisecond jitter from a resent desktop payload is allowed, but independent
 * back-to-back replays must never be hidden by a five-minute fuzzy match.
 * Database reconciliation performs the check atomically with insertion.
 */
internal object DesktopObservedReplayPolicy {
    private const val DUPLICATE_TIMESTAMP_TOLERANCE_MS = 1_000L

    fun isSamePlay(firstTimestampMs: Long, secondTimestampMs: Long): Boolean {
        val distance =
            maxOf(firstTimestampMs, secondTimestampMs) - minOf(firstTimestampMs, secondTimestampMs)
        return distance >= 0L && distance <= DUPLICATE_TIMESTAMP_TOLERANCE_MS
    }
}
