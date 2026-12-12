package me.avinas.tempo.service

/** Calculate the next retry wakeup without a timer when the queue is empty. */
internal object OfflineRetrySchedule {
    const val MIN_WAIT_MS = 1_000L
    private const val MAX_WAIT_MS = 60_000L

    // Durable deadlines use wall-clock timestamps; re-evaluate clock changes
    // at least once per minute while the queue is nonempty.
    fun waitMillis(nextAttemptAt: Long?, now: Long): Long? {
        if (nextAttemptAt == null) return null
        if (nextAttemptAt <= now) return MIN_WAIT_MS
        return (nextAttemptAt - now).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
    }
}
