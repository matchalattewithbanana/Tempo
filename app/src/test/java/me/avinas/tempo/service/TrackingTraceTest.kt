package me.avinas.tempo.service

import com.squareup.moshi.JsonReader
import java.io.StringWriter
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TrackingTraceTest {
    private val clock = TestClock()
    private val trace = TrackingTrace(clock, capacity = 2)

    @Test
    fun `disabling clears the in-memory trace and later recording starts at a new origin`() {
        trace.record(TrackingTrace.Event.SERVICE_STARTED)
        assertEquals(1, export().size)

        trace.setEnabled(true)
        trace.record(TrackingTrace.Event.SERVICE_STARTED)
        trace.setEnabled(false)
        assertEquals(1, export().size)

        clock.elapsed = 1_000L
        clock.wall += 1_000L
        trace.setEnabled(true)
        trace.record(TrackingTrace.Event.LISTENER_CONNECTED)

        val records = export()
        assertEquals(2, records.size)
        assertEquals(1.0, records.first()["version"])
        assertEquals(0.0, records[1]["elapsed_ms"])
        assertEquals(0.0, records[1]["wall_delta_ms"])
        assertEquals("LISTENER_CONNECTED", records[1]["event"])
    }

    @Test
    fun `export preserves relative clocks and finite signals within the ring limit`() {
        trace.setEnabled(true)
        trace.record(TrackingTrace.Event.SERVICE_STARTED)
        clock.elapsed += 200L
        clock.wall -= 3_600_000L
        trace.record(TrackingTrace.Event.PLAYER_STATE, state = 3, positionMs = 1_000L, speed = 1.5f)
        trace.record(TrackingTrace.Event.PLAYER_STATE, positionMs = -1L, speed = Float.NaN)

        val records = export()
        assertEquals(3, records.size)
        assertEquals(1.0, records.first()["dropped"])
        assertEquals(200.0, records[1]["elapsed_ms"])
        assertEquals(-3_600_000.0, records[1]["wall_delta_ms"])
        assertEquals(3.0, records[1]["state"])
        assertEquals(1_000.0, records[1]["position_ms"])
        assertEquals(1.5, records[1]["speed"])
        assertFalse(records[2].containsKey("position_ms"))
        assertFalse(records[2].containsKey("speed"))
    }

    @Test
    fun sessionEdgesAreAnonymousAndCannotCrossRecordings() {
        val recorder = TrackingTrace(clock)
        recorder.setEnabled(true)
        val session =
            PlaybackSession(
                "private.package",
                "private title",
                "private artist",
                null,
                clock = clock,
                trace = recorder
            )
        session.resume()
        session.resume()
        clock.elapsed += 31000L
        session.pause()
        session.pause()
        session.traceFinalized(session.calculateCurrentPlayDuration())
        val dump = StringWriter().also(recorder::writeTo).toString()
        assertFalse(dump.contains("private"))
        assertFalse(dump.contains(session.sessionId))
        assertEquals(4, dump.lines().count { it.contains("\"session\":1") })
        assertEquals(1, dump.lines().count { it.contains("\"duration_ms\":31000") })
        assertEquals(1L, recorder.summary.value.finalized)
        recorder.setEnabled(false)
        recorder.setEnabled(true)
        session.resume()
        assertEquals(TrackingTrace.Summary(), recorder.summary.value)
        assertEquals(1, StringWriter().also(recorder::writeTo).toString().trim().lines().size)
    }

    @Test
    fun exportedSessionEdgesReplayWithTheProductionSessionClock() {
        val recorder = TrackingTrace(clock)
        recorder.setEnabled(true)
        val original =
            PlaybackSession(
                "source",
                "title",
                "artist",
                null,
                isPlaying = true,
                clock = clock,
                trace = recorder
            )
        clock.elapsed += 20_000L
        clock.wall += 20_000L
        original.pause()
        clock.elapsed += 6_000L
        clock.wall -= 3_594_000L
        original.resume()
        clock.elapsed += 15_000L
        clock.wall += 15_000L
        original.pause()
        original.traceFinalized(original.calculateCurrentPlayDuration())
        val rows = StringWriter().also(recorder::writeTo).toString().lineSequence()
            .filter(String::isNotBlank).drop(1).map { line ->
                JsonReader.of(Buffer().writeUtf8(line)).use { it.readJsonValue() as Map<*, *> }
            }.toList()

        fun replay(): Pair<Long, Long> {
            val replayClock = TestClock()
            val start = rows.first()
            val session = PlaybackSession(
                "fixture",
                "fixture",
                "fixture",
                null,
                isPlaying = (start["state"] as Double).toInt() == 1,
                clock = replayClock
            )
            for (row in rows.drop(1)) {
                replayClock.elapsed = (row["elapsed_ms"] as Double).toLong()
                replayClock.wall = 1_800_000_000_000L + (row["wall_delta_ms"] as Double).toLong()
                when (row["event"]) {
                    "SESSION_PAUSED" -> session.pause()
                    "SESSION_RESUMED" -> session.resume()
                }
            }
            return session.calculateCurrentPlayDuration() to session.totalPauseDurationMs
        }
        assertEquals(35_000L to 6_000L, replay())
        assertEquals(replay(), replay())
        assertEquals(original.calculateCurrentPlayDuration(), replay().first)
    }

    @Test
    fun recentInterruptionsAreBoundedAndMalformedIntervalsAreIgnored() {
        val gaps = listOf(TrackingServiceHeartbeat.Gap(500L, null)) +
            (30L downTo 1L).map { TrackingServiceHeartbeat.Gap(it, it + 1L) }
        val encoded = TrackingServiceHeartbeat.encode(gaps)
        assertEquals(gaps.take(20), TrackingServiceHeartbeat.decode(encoded))
        assertEquals(gaps.take(1), TrackingServiceHeartbeat.decode("oops,0:1,5:3,500:0"))
    }

    private fun export(): List<Map<*, *>> = StringWriter().also(trace::writeTo)
        .toString().lineSequence().filter(String::isNotBlank).map { line ->
            JsonReader.of(Buffer().writeUtf8(line)).use { it.readJsonValue() as Map<*, *> }
        }.toList()

    private class TestClock(var wall: Long = 1_800_000_000_000, var elapsed: Long = 0) :
        PlaybackClock {
        override fun wallTimeMillis(): Long = wall
        override fun elapsedTimeMillis(): Long = elapsed
    }
}
