package me.avinas.tempo.data.repository

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the process-wide statistics result cache independently of Room and the
 * repository. Lifecycle memory callbacks can release results without opening
 * the database or constructing a repository just to discard an empty cache.
 */
@Singleton
class StatsCacheStore @Inject constructor() {
    internal val results = StatsResultCache(
        maxEntries = 64,
        ttlMillis = 5 * 60 * 1000L,
        maxWeight = 16_384,
        weigh = ::estimateStatsResultWeight
    )

    fun releaseRetainedResults() = results.releaseRetainedResults()
}
