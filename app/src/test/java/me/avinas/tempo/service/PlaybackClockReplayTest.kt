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
        val seeds = (0..63).toMutableList()
        if (System.getenv("GITHUB_EVENT_NAME") == "schedule") {
            seeds.addAll(List(256) { Random.nextInt() })
        }
        for (seed in seeds) {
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

    @Test
    fun gaplessAndCrossfadeShadowTimeExcludesSimultaneousPlayback() {
        for (overlap in listOf(0L, 3000L, 8000L, 12000L)) {
            val clock = Clock(1_700_000_000_000L)
            val edges = mutableListOf<Pair<Long, Int>>()
            val evidence = TrackingOverlapEvidence { edges.add(clock.elapsed to it) }
            val first = session(clock)
            evidence.sample(listOfNotNull(first.overlapCandidate()))
            clock.advance(60000L - overlap)
            if (overlap == 0L) first.pause()
            val second =
                PlaybackSession("second", "B", "Artist", null, clock = clock, isPlaying = true)
            evidence.sample(listOfNotNull(first.overlapCandidate(), second.overlapCandidate()))
            clock.advance(overlap)
            first.pause()
            evidence.sample(listOfNotNull(first.overlapCandidate(), second.overlapCandidate()))
            clock.advance(60000L - overlap)
            second.pause()
            val excluded = if (overlap == 0L) {
                assertTrue(edges.isEmpty())
                0L
            } else {
                assertEquals(listOf(2, 1), edges.map { it.second })
                edges.last().first - edges.first().first
            }
            val observed =
                first.calculateCurrentPlayDuration() + second.calculateCurrentPlayDuration()
            assertEquals(120000L, observed)
            assertEquals(clock.elapsed - 1000L, observed - excluded)
        }
    }

    @Test
    fun repeatedTracksAndSixHourInterruptionsNeverCountPausedTime() {
        val clock = Clock(1_700_000_000_000L)
        for (length in listOf(10000L, 25000L, 31000L, 180000L)) {
            repeat(10) {
                val play = session(clock)
                clock.advance(length / 2)
                play.pause()
                clock.advance(21600000L)
                play.resume()
                clock.advance(length / 2)
                play.pause()
                assertEquals(length, play.calculateCurrentPlayDuration())
                assertEquals(21600000L, play.totalPauseDurationMs)
            }
        }
    }

    @Test
    fun playbackAndPauseMatrixSurvivesWallClockCorrections() {
        val lengths = listOf(10_000L, 25_000L, 31_000L, 60_000L, 90_000L, 180_000L)
        val pauses = listOf(0L, 1_000L, 60_000L, 21_600_000L)
        val corrections = listOf(-3_600_000L, 86_400_000L)
        for (length in lengths) {
            for (pause in pauses) {
                for (correction in corrections) {
                    val clock = Clock(1_700_000_000_000L)
                    val play = session(clock)
                    val beforePause = length / 2
                    clock.advance(beforePause)
                    play.pause()
                    clock.advance(pause, correction)
                    play.resume()
                    clock.advance(length - beforePause)
                    play.pause()
                    val label = "length=$length pause=$pause correction=$correction"
                    assertEquals(label, length, play.calculateCurrentPlayDuration())
                    assertEquals(label, pause, play.totalPauseDurationMs)
                    assertTrue(label, play.calculateCompletionPercent() in 0..100)
                    val window = play.eventWindow()
                    assertTrue(label, window.endMs >= window.startMs)
                }
            }
        }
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
