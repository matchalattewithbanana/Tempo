package me.avinas.tempo.service

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSessionClockTest {
    private class FakeClock(var wall: Long, var elapsed: Long) : PlaybackClock {
        override fun wallTimeMillis() = wall

        override fun elapsedTimeMillis() = elapsed
    }

    @Test fun `default timestamps use the injected wall clock`() {
        val clock = FakeClock(wall = 42_000L, elapsed = 1_000L)
        val session = PlaybackSession(
            packageName = "player",
            title = "Song",
            artist = "Artist",
            album = null,
            clock = clock
        )

        assertEquals(42_000L, session.startTimestamp)
        assertEquals(42_000L, session.lastPositionUpdateTime)
    }

    @Test fun `replay excludes pauses and does not count wall clock jumps`() {
        fun replay(): List<Long> {
            val clock = FakeClock(wall = 100_000L, elapsed = 1_000L)
            val session = PlaybackSession(
                packageName = "player",
                title = "Song",
                artist = "Artist",
                album = null,
                startTimestamp = clock.wall,
                lastPositionUpdateTime = clock.wall,
                isPlaying = true,
                sessionId = "replay",
                clock = clock
            )
            clock.elapsed += 30_000L
            clock.wall += 30_000L
            session.pause()
            val first = session.calculateCurrentPlayDuration()
            clock.elapsed += 10_000L
            clock.wall -= 3_600_000L
            session.resume()
            clock.elapsed += 15_000L
            clock.wall += 15_000L
            session.pause()
            return listOf(
                first,
                session.calculateCurrentPlayDuration(),
                session.pauseCount.toLong()
            )
        }

        assertEquals(listOf(30_000L, 45_000L, 2L), replay())
        assertEquals(replay(), replay())
    }
}
