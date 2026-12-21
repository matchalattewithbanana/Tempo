package me.avinas.tempo.service

/** Wall-clock coordinates for a play whose duration was measured independently. */
internal data class PlaybackEventWindow(val startMs: Long, val endMs: Long) {
    companion object {
        fun forSession(
            startedAtMs: Long,
            nowMs: Long,
            elapsedMs: Long,
            listenedMs: Long
        ): PlaybackEventWindow {
            val initialStart = startedAtMs.coerceAtLeast(0L)
            val span = maxOf(elapsedMs, listenedMs, 0L)
            val projectedEnd = initialStart + span.coerceAtMost(Long.MAX_VALUE - initialStart)
            return withObservedEnd(initialStart, minOf(nowMs, projectedEnd), listenedMs)
        }

        fun withObservedEnd(
            startedAtMs: Long,
            observedEndMs: Long,
            listenedMs: Long
        ): PlaybackEventWindow {
            // The start is part of the durable session identity used during recovery.
            val start = startedAtMs.coerceAtLeast(0L)
            val span = listenedMs.coerceIn(0L, Long.MAX_VALUE - start)
            return PlaybackEventWindow(start, maxOf(observedEndMs, start + span))
        }
    }
}
