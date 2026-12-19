package me.avinas.tempo.ui

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import me.avinas.tempo.ui.util.UiTimestampFormatter
import me.avinas.tempo.ui.util.formatClockDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiTimeFormatterTest {
    private val now = Instant.parse("2026-12-13T12:30:00Z")
    private val utc = ZoneId.of("UTC")
    private val english = UiTimestampFormatter(Locale.US)

    @Test fun clockDurationsUseLocaleDigitsAndPadOnlySubordinateUnits() {
        assertEquals("0:00", formatClockDuration(-500L, Locale.US))
        assertEquals("0:09", formatClockDuration(9_999L, Locale.US))
        assertEquals("2:05", formatClockDuration(125_000L, Locale.US))
        assertEquals("1:01:01", formatClockDuration(3_661_000L, Locale.US))
        assertEquals("٢:٠٥", formatClockDuration(125_000L, Locale.forLanguageTag("ar-EG")))
    }

    @Test fun relativeLabelsSwitchLocaleAndDateFallbackKeepsRequestedDetail() {
        val yesterday = now.minusSeconds(86_400L)
        assertEquals("yesterday", english.formatRelative(yesterday, now, utc, includeTime = false))
        assertEquals(
            "hier",
            UiTimestampFormatter(
                Locale.FRANCE
            ).formatRelative(yesterday, now, utc, includeTime = true)
        )

        val tenMinutesAgo = now.minusSeconds(600L)
        val englishLabel = english.formatRelative(tenMinutesAgo, now, utc, includeTime = false)
        val frenchLabel = UiTimestampFormatter(
            Locale.FRANCE
        ).formatRelative(tenMinutesAgo, now, utc, includeTime = false)
        assertTrue(englishLabel.contains("10"))
        assertTrue(frenchLabel.contains("10"))
        assertNotEquals(englishLabel, frenchLabel)

        val old = now.minusSeconds(7 * 86_400L)
        val date = english.formatRelative(old, now, utc, includeTime = false)
        val dateAndTime = english.formatRelative(old, now, utc, includeTime = true)
        assertEquals(english.formatDateTime(old, utc), dateAndTime)
        assertNotEquals(date, dateAndTime)
    }

    @Test fun nextDayPredictionAndClockSkewDoNotReadAsRecentPast() {
        val future = now.plusSeconds(3_600L)
        assertEquals(
            english.formatDateTime(future, utc),
            english.formatRelative(future, now, utc, includeTime = false)
        )
        val smallSkew = now.plusSeconds(30L)
        assertEquals(
            english.formatRelative(now, now, utc, includeTime = false),
            english.formatRelative(smallSkew, now, utc, includeTime = false)
        )
    }

    @Test fun calendarLabelsUseTheDisplayZoneAfterDaylightSavingChanges() {
        val beforeFallBack = Instant.parse("2026-10-31T16:00:00Z")
        val afterFallBack = Instant.parse("2026-11-01T18:00:00Z")
        val newYork = ZoneId.of("America/New_York")
        assertEquals(
            "yesterday",
            english.formatRelative(beforeFallBack, afterFallBack, newYork, includeTime = false)
        )
    }
}
