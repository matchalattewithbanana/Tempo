package me.avinas.tempo.ui.util

import android.icu.text.DisplayContext
import android.icu.text.MeasureFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.icu.text.RelativeDateTimeFormatter.Style
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Playback length and compact listening totals use the same clock notation. */
internal fun formatClockDuration(millis: Long, locale: Locale): String {
    val seconds = millis.coerceAtLeast(0L) / 1_000L
    val hours = seconds / 3_600L
    val remaining = seconds % 60L
    return if (hours > 0L) {
        String.format(locale, "%d:%02d:%02d", hours, seconds / 60L % 60L, remaining)
    } else {
        String.format(locale, "%d:%02d", seconds / 60L, remaining)
    }
}

@Composable
internal fun displayClockDuration(millis: Long): String {
    val locale = observableLocale()
    return remember(millis, locale) { formatClockDuration(millis, locale) }
}

/** Settings show named units so a limit is easy to distinguish from a time of day. */
@Composable
internal fun displayDurationUnits(millis: Long): String {
    val locale = observableLocale()
    return remember(millis, locale) {
        val totalSeconds = millis.coerceAtLeast(0L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = totalSeconds / 60L % 60L
        val seconds = totalSeconds % 60L
        val units = buildList {
            if (hours > 0L) add(Measure(hours, MeasureUnit.HOUR))
            if (minutes > 0L || hours > 0L) add(Measure(minutes, MeasureUnit.MINUTE))
            add(Measure(seconds, MeasureUnit.SECOND))
        }
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
            .formatMeasures(*units.toTypedArray())
    }
}

internal class UiTimestampFormatter(locale: Locale) {
    private val relative = RelativeDateTimeFormatter.getInstance(
        ULocale.forLocale(locale),
        null,
        Style.SHORT,
        DisplayContext.CAPITALIZATION_NONE
    )
    private val digits = DecimalStyle.of(locale)
    private val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale).withDecimalStyle(digits)
    private val dateAndTime = DateTimeFormatter.ofLocalizedDateTime(
        FormatStyle.MEDIUM,
        FormatStyle.SHORT
    )
        .withLocale(locale).withDecimalStyle(digits)

    fun formatDateTime(timestamp: Instant, zone: ZoneId): String =
        dateAndTime.format(timestamp.atZone(zone))

    fun formatRelative(
        timestamp: Instant,
        now: Instant,
        zone: ZoneId,
        includeTime: Boolean
    ): String {
        val elapsed = Duration.between(timestamp, now)
        if (elapsed < Duration.ofMinutes(-1)) return formatDateTime(timestamp, zone)
        if (elapsed <
            Duration.ofMinutes(1)
        ) {
            return relative.format(Direction.PLAIN, AbsoluteUnit.NOW)
        }
        if (elapsed < Duration.ofHours(1)) {
            return relative.format(
                elapsed.toMinutes().toDouble(),
                Direction.LAST,
                RelativeUnit.MINUTES
            )
        }
        if (elapsed < Duration.ofDays(1)) {
            return relative.format(elapsed.toHours().toDouble(), Direction.LAST, RelativeUnit.HOURS)
        }
        val localDate = timestamp.atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(localDate, now.atZone(zone).toLocalDate())
        return when {
            days == 1L -> relative.format(Direction.LAST, AbsoluteUnit.DAY)
            days in 2L..6L -> relative.format(days.toDouble(), Direction.LAST, RelativeUnit.DAYS)
            includeTime -> formatDateTime(timestamp, zone)
            else -> date.format(localDate)
        }
    }
}

@Composable
internal fun displayRelativeTimestamp(timestamp: Long, includeTime: Boolean = false): String {
    val locale = observableLocale()
    val formatter = remember(locale) { UiTimestampFormatter(locale) }
    return formatter.formatRelative(
        Instant.ofEpochMilli(timestamp),
        Instant.now(),
        ZoneId.systemDefault(),
        includeTime
    )
}

@Composable
internal fun displayAbsoluteTimestamp(timestamp: Long): String {
    val locale = observableLocale()
    val zone = ZoneId.systemDefault()
    return remember(timestamp, locale, zone) {
        UiTimestampFormatter(locale).formatDateTime(Instant.ofEpochMilli(timestamp), zone)
    }
}
