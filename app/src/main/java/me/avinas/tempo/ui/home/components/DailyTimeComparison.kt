package me.avinas.tempo.ui.home.components

import kotlin.math.abs

internal enum class DailyChangeKind { SAME, NO_BASELINE, ABSOLUTE, PERCENT }

internal data class DailyTimeChange(
    val kind: DailyChangeKind,
    val deltaMs: Long,
    val percent: Double? = null
)

/** Do not turn a few seconds of baseline into a visually enormous percentage. */
internal fun dailyTimeChange(currentMs: Long, previousMs: Long): DailyTimeChange {
    val current = currentMs.coerceAtLeast(0L)
    val previous = previousMs.coerceAtLeast(0L)
    val delta = current - previous
    if (delta == 0L) return DailyTimeChange(DailyChangeKind.SAME, 0L)
    if (previous == 0L) return DailyTimeChange(DailyChangeKind.NO_BASELINE, delta)
    if (previous < 60_000L) return DailyTimeChange(DailyChangeKind.ABSOLUTE, delta)
    val percent = delta.toDouble() / previous * 100
    // Keep small but real differences visible rather than rounding to 0%.
    if (abs(percent) < 0.5) return DailyTimeChange(DailyChangeKind.ABSOLUTE, delta)
    return DailyTimeChange(DailyChangeKind.PERCENT, delta, percent)
}

internal fun dailyListeningShare(currentMs: Long, previousMs: Long): Float? {
    val current = currentMs.coerceAtLeast(0L).toDouble()
    val previous = previousMs.coerceAtLeast(0L).toDouble()
    val total = current + previous
    return if (total == 0.0) null else (current / total).toFloat()
}
