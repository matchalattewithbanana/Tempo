package me.avinas.tempo.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingProgressPolicyTest {
    @Test
    fun activePlaybackUsesExpressiveProgress() {
        assertFalse(useFlatPlaybackProgress(true, false, 20_000L, 180_000L))
    }

    @Test
    fun pausedPlaybackAndReducedMotionUseFlatProgress() {
        assertTrue(useFlatPlaybackProgress(false, false, 20_000L, 180_000L))
        assertTrue(useFlatPlaybackProgress(true, true, 20_000L, 180_000L))
    }

    @Test
    fun completedOrUnknownDurationUsesFlatProgress() {
        assertTrue(useFlatPlaybackProgress(true, false, 180_000L, 180_000L))
        assertTrue(useFlatPlaybackProgress(true, false, 0L, 0L))
    }
}
