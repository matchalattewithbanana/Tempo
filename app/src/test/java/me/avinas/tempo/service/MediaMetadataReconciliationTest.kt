package me.avinas.tempo.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMetadataReconciliationTest {
    private val policy = MediaMetadataReconciliation()

    @Test
    fun requiresTwoStableChangedTitlesForTheSameSession() {
        assertFalse(policy.observe("player", "session", "Old", "New", true, 0L))
        assertFalse(policy.observe("player", "session", "Old", "New", true, 9_999L))
        assertTrue(policy.observe("player", "session", "Old", "New", true, 10_000L))
        assertFalse(policy.observe("player", "session", "Old", "New", true, 10_001L))
    }

    @Test
    fun ignoresMissingPausedOrTransientMetadata() {
        assertFalse(policy.observe("player", "session", "Old", "New", true, 0L))
        assertFalse(policy.observe("player", "session", "Old", null, true, 10_000L))
        assertFalse(policy.observe("player", "session", "Old", "New", false, 20_000L))
        assertFalse(policy.observe("player", "session", "Old", "Other", true, 30_000L))
        assertFalse(policy.observe("player", "session", "Old", "New", true, 40_000L))
        assertFalse(policy.observe("player", "session", "Old", "Old", true, 50_000L))
    }

    @Test
    fun resetsForNewSessionAndKeepsSourcesIndependent() {
        assertFalse(policy.observe("a", "old", "A", "B", true, 0L))
        assertFalse(policy.observe("b", "old", "A", "B", true, 10_000L))
        assertFalse(policy.observe("a", "new", "A", "B", true, 10_000L))
        assertTrue(policy.observe("b", "old", "A", "B", true, 20_000L))
        assertTrue(policy.observe("a", "new", "A", "B", true, 20_000L))
    }

    @Test
    fun limitsMetadataReadsAndRecoversFromClockReset() {
        assertTrue(policy.shouldRead("a", 1_000L))
        assertFalse(policy.shouldRead("a", 10_999L))
        assertTrue(policy.shouldRead("b", 10_999L))
        assertTrue(policy.shouldRead("a", 11_000L))
        assertTrue(policy.shouldRead("a", 500L))
        policy.forget("a")
        assertTrue(policy.shouldRead("a", 501L))
    }
}
