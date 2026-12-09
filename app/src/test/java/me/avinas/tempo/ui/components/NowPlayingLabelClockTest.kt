package me.avinas.tempo.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingLabelClockTest {
    private val started = 1_000L

    @Test fun wakesAtFreshnessVerificationAndExpiryBoundaries() {
        assertEquals(started + PLAYBACK_FRESH_MS, nextPlaybackLabelChange(started, started, started))
        assertEquals(started + PLAYBACK_VERIFIED_MS, nextPlaybackLabelChange(started + PLAYBACK_FRESH_MS, started, started))
        assertEquals(started + PLAYBACK_VISIBLE_MS, nextPlaybackLabelChange(started + PLAYBACK_VERIFIED_MS, started, started))
        assertNull(nextPlaybackLabelChange(started + PLAYBACK_VISIBLE_MS, started, started))
    }

    @Test fun catchesFutureTimestampAndStopsWhenExpiredWithoutVerification() {
        assertEquals(started, nextPlaybackLabelChange(started - 1, started, null))
        assertNull(nextPlaybackLabelChange(started + PLAYBACK_VISIBLE_MS + 1, started, null))
    }
}
