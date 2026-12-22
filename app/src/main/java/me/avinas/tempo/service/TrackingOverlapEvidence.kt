package me.avinas.tempo.service

/** Evaluates a candidate primary player in local diagnostics without changing saved events. */
internal class TrackingOverlapEvidence(private val record: (Int) -> Unit) {
    data class ActivePlayer(val source: String, val resumedElapsedMs: Long)

    private var primary: String? = null
    private var activeCount = 0

    @Synchronized
    fun sample(players: List<ActivePlayer>) {
        val previousPrimary = primary
        val previousCount = activeCount
        primary = players.maxWithOrNull(
            compareBy<ActivePlayer> { it.resumedElapsedMs }
                .thenBy { it.source == previousPrimary }
                .thenBy { it.source }
        )?.source
        activeCount = players.size

        if (maxOf(activeCount, previousCount) >= 2 &&
            (activeCount != previousCount || primary != previousPrimary)
        ) {
            record(activeCount)
        }
    }
}
