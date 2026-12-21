package me.avinas.tempo.service

import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackClockReplayTest {
    private data class Clock(
        var wall: Long,
        var elapsed: Long = 1_000L,
        var zone: ZoneId = ZoneId.of("UTC")
    ) : PlaybackClock {
        override fun wallTimeMillis() = wall
        override fun elapsedTimeMillis() = elapsed
        override fun deviceZone() = zone

        fun advance(ms: Long, correction: Long = 0L) {
            elapsed += ms
            wall += ms + correction
        }
    }

    private data class Result(
        val duration: Long,
        val pauseDuration: Long,
        val completion: Int,
        val window: PlaybackEventWindow
    )

    @Test
    fun wallJumpsPreserveListeningCoverageAndPauseDuration() {
        for (jump in listOf(-86_400_000L, -3_600_000L, 0L, 3_600_000L, 86_400_000L)) {
            val clock = Clock(1_700_000_000_000L)
            val session = session(clock)
            session.updatePosition(0L, true)
            clock.advance(19_000L)
            session.updatePosition(19_000L, true)
            session.pause()
            clock.advance(7_000L, jump)
            session.resume()
            clock.advance(12_000L)
            session.updatePosition(31_000L, true)
            session.pause()

            assertEquals(31_000L, session.calculateCurrentPlayDuration())
            assertEquals(7_000L, session.totalPauseDurationMs)
            assertEquals(31, session.calculateCompletionPercent())
            val window = session.eventWindow()
            assertEquals(session.startTimestamp, window.startMs)
            assertTrue(window.endMs - window.startMs in 31_000L..38_000L)
        }
    }

    @Test
    fun seededTracesReplayDeterministicallyAfterClockChanges() {
        for (seed in 0..63) {
            val first = replay(seed)
            assertEquals("seed $seed", first, replay(seed))
            assertTrue(first.completion in 0..100)
            assertTrue(first.pauseDuration >= 0L)
        }
    }

    @Test
    fun backwardCorrectionPreservesTheRecoveryIdentityAndSpan() {
        val start = 1_700_000_000_000L
        val recovered = PlaybackEventWindow.withObservedEnd(start, start - 3_600_000L, 30_000L)
        assertEquals(PlaybackEventWindow(start, start + 30_000L), recovered)
        assertEquals(
            recovered,
            PlaybackEventWindow.forSession(start, start - 3_600_000L, 30_000L, 30_000L)
        )
    }

    @Test
    fun sessionIdleChecksUseTheLastMonotonicSignal() {
        val clock = Clock(1_700_000_000_000L)
        val session = session(clock)
        clock.advance(20_000L, 86_400_000L)
        session.updatePosition(20_000L, true)
        assertEquals(21_000L, session.lastSignalElapsedMs())
        clock.advance(5_000L, -86_400_000L)
        session.pause()
        assertEquals(26_000L, session.lastSignalElapsedMs())
    }

    @Test
    fun startingTimezoneSurvivesTravelAndUsesTheOffsetForDSTAtThatInstant() {
        val summer = java.time.Instant.parse("2024-07-01T12:00:00Z").toEpochMilli()
        val winter = java.time.Instant.parse("2024-01-01T12:00:00Z").toEpochMilli()
        val clock = Clock(summer, zone = ZoneId.of("America/New_York"))
        val summerSession = session(clock)
        clock.zone = ZoneId.of("Asia/Kolkata")
        assertEquals(-240, summerSession.startOffsetMinutes)
        assertEquals(330, session(clock).startOffsetMinutes)
        assertEquals(
            -300,
            session(Clock(winter, zone = ZoneId.of("America/New_York"))).startOffsetMinutes
        )
    }

    private fun replay(seed: Int): Result {
        val random = Random(seed)
        val clock = Clock(1_700_000_000_000L)
        val session = session(clock)
        var playedMs = 0L
        var pausedMs = 0L
        var positionMs = 0L
        session.updatePosition(positionMs, true)
        repeat(30) {
            val interval = random.nextLong(100L, 4_000L)
            val correction = random.nextLong(-60_000L, 60_001L)
            when (random.nextInt(4)) {
                0 -> session.pause()
                1 -> session.resume()
            }
            if (session.isPlaying) {
                playedMs += interval
                positionMs += interval
            } else {
                pausedMs += interval
            }
            clock.advance(interval, correction)
            if (random.nextInt(6) == 0) positionMs = random.nextLong(100_000L)
            session.updatePosition(positionMs, session.isPlaying)
        }
        session.resume()
        session.pause()
        assertEquals("listening time, seed $seed", playedMs, session.calculateCurrentPlayDuration())
        assertEquals("pause time, seed $seed", pausedMs, session.totalPauseDurationMs)
        return Result(
            playedMs,
            pausedMs,
            session.calculateCompletionPercent(),
            session.eventWindow()
        )
    }

    private fun session(clock: Clock) = PlaybackSession(
        packageName = "test.player",
        title = "Fixture",
        artist = "Example",
        album = null,
        isPlaying = true,
        estimatedDurationMs = 100_000L,
        sessionId = "clock-replay",
        clock = clock
    )
}
