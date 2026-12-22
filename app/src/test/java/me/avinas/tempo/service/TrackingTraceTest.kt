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
