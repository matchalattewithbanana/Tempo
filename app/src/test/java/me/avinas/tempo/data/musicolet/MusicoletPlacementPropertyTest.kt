package me.avinas.tempo.data.musicolet

import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicoletPlacementPropertyTest {
    @Test
    fun everyRequestedPlayIsPlacedOrReportedAcrossLocalDayBoundaries() {
        val random = Random(20261221)
        val days = listOf(
            "America/New_York" to "2026-03-08",
            "America/New_York" to "2026-11-01",
            "Australia/Lord_Howe" to "2026-10-04",
            "Asia/Kolkata" to "2026-01-01"
        )
        for ((name, date) in days) {
            val zone = ZoneId.of(name)
            val day = LocalDate.parse(date)
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val bucket = MusicoletPlaySynthesizer.Bucket(start, end)
            val spacing = MusicoletPlaySynthesizer.MIN_SPACING_MS
            val edges = listOf(start - 1, start, start + spacing - 1, start + spacing, end, end + 1)
            repeat(64) { index ->
                val cutoff = edges.getOrNull(index) ?: random.nextLong(start, end)
                val requested = if (index == 6) 0 else random.nextInt(1, 257)
                val context = "$name $date cutoff=$cutoff requested=$requested"
                val result = MusicoletPlaySynthesizer.spread(bucket, requested, cutoff, zone)
                val times = result.timestamps
                assertEquals(
                    context,
                    result,
                    MusicoletPlaySynthesizer.spread(bucket, requested, cutoff, zone)
                )
                assertEquals(context, requested.toLong(), times.size + result.dropped)
                assertTrue(context, result.dropped >= 0)
                assertTrue(context, times.all { it >= start && it < minOf(end, cutoff) })
                assertTrue(context, times.zipWithNext().all { (a, b) -> b - a >= spacing })
                if (cutoff >= end) assertTrue(context, times.isNotEmpty())
            }
        }
    }
}
