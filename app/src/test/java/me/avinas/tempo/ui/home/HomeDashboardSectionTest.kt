package me.avinas.tempo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import me.avinas.tempo.data.stats.CombinedBasicStats
import me.avinas.tempo.data.stats.TimeRange

class HomeDashboardSectionTest {
    @Test
    fun emptyTotalsAreLoadedEvenBeforeSecondarySectionsArrive() {
        val totals = HomeDashboardLoader.Section.Totals(CombinedBasicStats(0L, 0, 0, 0, 0))

        val loaded = HomeUiState().withDashboardSection(totals)
        val withOptionalFailure = loaded.copy(loadFailed = true)

        assertTrue(withOptionalFailure.hasLoadedTotals)
        assertFalse(withOptionalFailure.hasData)
        assertFalse(HomeUiState().hasLoadedTotals)
    }

    @Test
    fun summaryDoesNotOverwriteIdentityOrTotals() {
        val initial = HomeUiState(
            selectedTimeRange = TimeRange.THIS_MONTH,
            totalListeningTimeMs = 123_456L,
            userName = "Listener",
            hasData = true,
        )
        val summary = HomeDashboardLoader.Section.Summary(
            comparison = null,
            dailyListening = emptyList(),
            chartLabels = listOf("Mon"),
            activeDaysCount = 2,
            totalDaysCount = 30,
            peakDayMs = 100_000L,
            dailyAverageMs = 61_728L,
        )
        val result = initial.withDashboardSection(summary)
        assertEquals(123_456L, result.totalListeningTimeMs)
        assertEquals("Listener", result.userName)
        assertTrue(result.hasData)
        assertEquals(TimeRange.THIS_MONTH, result.selectedTimeRange)
        assertEquals(61_728L, result.dailyAvgMs)
        assertEquals(listOf("Mon"), result.chartLabels)
    }

    @Test
    fun identityAndSummaryMayArriveInEitherOrder() {
        val initial = HomeUiState(totalListeningTimeMs = 42L)
        val identity = HomeDashboardLoader.Section.Identity("Listener", null, false, true)
        val summary = HomeDashboardLoader.Section.Summary(null, emptyList(), emptyList(), 1, 7, 42, 42)
        assertEquals(
            initial.withDashboardSection(identity).withDashboardSection(summary),
            initial.withDashboardSection(summary).withDashboardSection(identity),
        )
    }

    @Test
    fun todayPreviewDoesNotReplaceExtendedRankings() {
        val artist = me.avinas.tempo.data.stats.TopArtist(
            artist = "Detailed artist",
            playCount = 5,
            totalTimeMs = 120_000L,
            uniqueTracks = 3,
            firstPlayed = 1L,
            lastPlayed = 2L,
        )
        val initial = HomeUiState(todayTopArtists = listOf(artist))
        val preview = artist.copy(artist = "Preview artist")
        val update = HomeDashboardLoader.Section.Today(null, null, preview, emptyList(), null)
        val result = initial.withDashboardSection(update)
        assertEquals(listOf(artist), result.todayTopArtists)
        assertEquals(preview, result.todayTopArtist)
    }
}
