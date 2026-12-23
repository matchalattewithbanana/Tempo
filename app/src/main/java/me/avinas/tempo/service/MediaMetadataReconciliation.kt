package me.avinas.tempo.service

/** Requires a stable changed title before asking the normal transition path to rescan. */
internal class MediaMetadataReconciliation {
    private data class Candidate(val sessionId: String, val title: String, val firstSeenMs: Long)
    private val candidates = mutableMapOf<String, Candidate>()
    private val lastRead = mutableMapOf<String, Long>()

    @Synchronized
    fun shouldRead(source: String, nowMs: Long): Boolean {
        val previous = lastRead[source]
        if (previous != null && nowMs >= previous && nowMs - previous < READ_INTERVAL_MS) {
            return false
        }
        lastRead[source] = nowMs
        return true
    }

    @Synchronized
    fun observe(
        source: String,
        sessionId: String,
        currentTitle: String,
        observedTitle: String?,
        playing: Boolean,
        nowMs: Long
    ): Boolean {
        if (!playing || observedTitle.isNullOrBlank() || observedTitle == currentTitle) {
            candidates.remove(source)
            return false
        }
        val previous = candidates[source]
        if (previous == null || previous.sessionId != sessionId ||
            previous.title != observedTitle || nowMs < previous.firstSeenMs
        ) {
            candidates[source] = Candidate(sessionId, observedTitle, nowMs)
            return false
        }
        if (nowMs - previous.firstSeenMs < READ_INTERVAL_MS) return false
        candidates.remove(source)
        return true
    }

    @Synchronized
    fun forget(source: String) {
        candidates.remove(source)
        lastRead.remove(source)
    }

    private companion object {
        const val READ_INTERVAL_MS = 10_000L
    }
}
