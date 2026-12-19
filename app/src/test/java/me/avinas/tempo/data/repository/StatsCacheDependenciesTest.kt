package me.avinas.tempo.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsCacheDependenciesTest {
    @Test
    fun generalEnrichmentPreservesOnlyAuditedEventOnlyFamilies() {
        for (key in listOf(
            "hourly_dist_TODAY",
            "dow_dist_THIS_WEEK",
            "streak",
            "earliest_data_timestamp",
            "period_comp_THIS_WEEK_leeway0"
        )) {
            assertFalse(key, StatsCacheDependencies.affectedByMetadata(key, artworkOnly = false))
        }
        for (key in listOf(
            "totals_TODAY",
            "overview_ALL_TIME",
            "daily_THIS_WEEK",
            "artist_ranking_ALL_TIME",
            "top_albums_TODAY",
            "insights_TODAY",
            "unknown"
        )) {
            assertTrue(key, StatsCacheDependencies.affectedByMetadata(key, artworkOnly = false))
        }
    }

    @Test
    fun confirmedArtworkWritePreservesNumericalTotalsButInvalidatesRankings() {
        for (key in listOf(
            "totals_TODAY",
            "overview_THIS_WEEK",
            "daily_ALL_TIME",
            "monthly_ALL_TIME",
            "yoy_2026",
            "artist_ranking_ALL_TIME"
        )) {
            assertFalse(key, StatsCacheDependencies.affectedByMetadata(key, artworkOnly = true))
        }
        for (key in listOf("artist_details_42", "top_tracks_TODAY", "history_live_", "unknown")) {
            assertTrue(key, StatsCacheDependencies.affectedByMetadata(key, artworkOnly = true))
        }
    }

    @Test
    fun filterChangePreservesRawTemporalFamiliesOnly() {
        assertFalse(
            StatsCacheDependencies.affectedByContentFilter("streak|calendar:2026-12-05:UTC")
        )
        assertFalse(StatsCacheDependencies.affectedByContentFilter("period_comp_THIS_MONTH"))
        assertTrue(StatsCacheDependencies.affectedByContentFilter("overview_ALL_TIME"))
        assertTrue(StatsCacheDependencies.affectedByContentFilter("artist_ranking_TODAY"))
        assertTrue(StatsCacheDependencies.affectedByContentFilter("unknown"))
    }
}
