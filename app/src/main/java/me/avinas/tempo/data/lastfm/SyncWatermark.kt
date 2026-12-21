package me.avinas.tempo.data.lastfm

/** Last.fm serves newest pages first, so an incomplete walk cannot advance `from`. */
internal object SyncWatermark {
    fun nextCursor(currentCursor: Long, newestProcessedMs: Long?, fullyScanned: Boolean): Long {
        if (!fullyScanned || newestProcessedMs == null) return currentCursor
        return maxOf(newestProcessedMs / 1_000L, currentCursor)
    }
}
