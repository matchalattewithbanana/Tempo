package me.avinas.tempo.data.repository

/**
 * Conservative dependency policy for the existing string cache keys.
 * Event-only families read listening_events, never tracks or enriched metadata.
 * Only an explicit artist-image write is eligible for artwork-only invalidation.
 * Unknown families are invalidated rather than assumed safe.
 */
internal object StatsCacheDependencies {
    private val eventOnlyPrefixes = listOf(
        "hourly_dist_", "dow_dist_", "active_days_", "peak_day_",
        "most_active_hour_", "most_active_day_", "period_comp_",
    )
    private val artworkIndependentPrefixes = listOf(
        "totals_", "overview_", "daily_", "monthly_", "yoy_",
    )

    fun affectedByMetadata(key: String, artworkOnly: Boolean): Boolean {
        val familyKey = key.substringBeforeLast("|calendar:")
        if (familyKey == "streak" || familyKey == "earliest_data_timestamp") return false
        if (eventOnlyPrefixes.any(key::startsWith)) return false
        if (artworkOnly && artworkIndependentPrefixes.any(key::startsWith)) return false
        return true
    }
}
