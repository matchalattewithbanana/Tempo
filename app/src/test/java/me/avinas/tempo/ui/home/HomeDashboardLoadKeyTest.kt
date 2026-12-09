package me.avinas.tempo.ui.home

import java.time.LocalDate
import java.time.ZoneId
import me.avinas.tempo.data.stats.TimeRange
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDashboardLoadKeyTest {
    private val saved = HomeDashboardLoadKey(
        request = HomeDashboardLoader.Request(TimeRange.TODAY, false, emptySet(), true),
        revision = 7,
        date = LocalDate.of(2026, 12, 9),
        zone = ZoneId.of("Asia/Kolkata"),
    )

    @Test fun sameDashboardCanBeReusedOnReturn() {
        assertTrue(saved.copy().canReuse(saved, hasTotals = true, loadFailed = false))
        assertFalse(saved.canReuse(saved, hasTotals = false, loadFailed = false))
        assertFalse(saved.canReuse(saved, hasTotals = true, loadFailed = true))
    }

    @Test fun writesDateChangesAndAppearanceChangesRequireReload() {
        val changes = listOf(
            saved.copy(revision = 8),
            saved.copy(date = saved.date.plusDays(1)),
            saved.copy(zone = ZoneId.of("UTC")),
            saved.copy(request = saved.request.copy(timeRange = TimeRange.ALL_TIME)),
            saved.copy(request = saved.request.copy(extended = true)),
            saved.copy(request = saved.request.copy(showSummaryChart = false)),
        )
        assertTrue(changes.none { it.canReuse(saved, hasTotals = true, loadFailed = false) })
    }
}
