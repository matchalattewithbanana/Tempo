package me.avinas.tempo.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyTimeComparisonTest {
    @Test fun zeroBaselineDoesNotInventGrowthOrEquality() {
        assertEquals(DailyChangeKind.SAME, dailyTimeChange(0, 0).kind)
        assertEquals(
            DailyTimeChange(DailyChangeKind.NO_BASELINE, 60_000),
            dailyTimeChange(60_000, 0)
        )
    }

    @Test fun tinyBaselineUsesAbsoluteChangeInBothDirections() {
        assertEquals(
            DailyTimeChange(DailyChangeKind.ABSOLUTE, 3_595_000),
            dailyTimeChange(3_600_000, 5_000)
        )
        assertEquals(DailyTimeChange(DailyChangeKind.ABSOLUTE, -5_000), dailyTimeChange(0, 5_000))
        assertEquals(DailyTimeChange(DailyChangeKind.ABSOLUTE, 1), dailyTimeChange(60_001, 60_000))
    }

    @Test fun sufficientBaselineUsesRealPercent() {
        assertEquals(
            DailyTimeChange(DailyChangeKind.PERCENT, 60_000, 100.0),
            dailyTimeChange(120_000, 60_000)
        )
        assertEquals(
            DailyTimeChange(DailyChangeKind.PERCENT, -60_000, -100.0),
            dailyTimeChange(0, 60_000)
        )
    }

    @Test fun shareBarDoesNotFabricateActivityAndAvoidsOverflow() {
        assertNull(dailyListeningShare(0, 0))
        assertEquals(0f, requireNotNull(dailyListeningShare(0, 60_000)), 0f)
        assertEquals(1f, requireNotNull(dailyListeningShare(60_000, 0)), 0f)
        assertEquals(0.5f, requireNotNull(dailyListeningShare(Long.MAX_VALUE, Long.MAX_VALUE)), 0f)
        assertEquals(0.01f, requireNotNull(dailyListeningShare(1, 99)), 0.000001f)
    }
}
