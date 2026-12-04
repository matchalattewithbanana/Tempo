package me.avinas.tempo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import me.avinas.tempo.data.stats.TimeRange

class HomeDashboardSectionTest {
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
}
