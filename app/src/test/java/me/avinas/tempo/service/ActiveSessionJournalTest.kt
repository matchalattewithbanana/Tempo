package me.avinas.tempo.service

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveSessionJournalTest {
    private fun state(id: String) = SessionState(
        sessionId = id, packageName = "player", trackId = 1L,
        trackTitle = "Song", trackArtist = "Artist", trackAlbum = null,
        startTimestamp = 1L, lastResumeTimestamp = 1L, totalPlayedMs = 60_000L,
        isPlaying = false, pauseCount = 0, estimatedDurationMs = null,
    )

    private class Storage(initial: Map<String, SessionState>) : SessionJournalStorage {
        var saved = initial
        var active = true
        var failWrite = false
        override suspend fun saveSessions(sessions: Map<String, SessionState>) {
            check(!failWrite)
            saved = sessions.toMap()
        }
        override suspend fun loadSessions() = saved.values.toList()
        override suspend fun clearSessions() = saveSessions(emptyMap())
        override suspend fun markServiceActive() { active = true }
        override suspend fun markServiceInactive() { active = false }
        override suspend fun wasUncleanShutdown() = active
    }

    @Test fun checkpointBeforeRecoveryPreservesOldAndNewSessions() = runTest {
        val old = state("old")
        val live = state("live")
        val storage = Storage(mapOf(old.sessionId to old))
        val journal = ActiveSessionJournal(storage, this)
        journal.checkpointSnapshot(mapOf(live.sessionId to live))
        assertEquals(setOf("old", "live"), storage.saved.keys)
        assertEquals(listOf(old), journal.beginRun())
        journal.recoveryHandled()
        assertEquals(mapOf("live" to live), storage.saved)
        assertTrue(storage.active)
        assertTrue(journal.completeCleanShutdown())
        assertFalse(storage.active)
        assertTrue(storage.saved.isEmpty())
    }

    @Test fun failedRecoveryRetirementKeepsOldSessionsAcrossShutdown() = runTest {
        val old = state("old")
        val live = state("live")
        val storage = Storage(mapOf("old" to old))
        val journal = ActiveSessionJournal(storage, this)
        assertEquals(listOf(old), journal.beginRun())
        journal.checkpointSnapshot(mapOf("live" to live))
        storage.failWrite = true
        assertTrue(runCatching { journal.recoveryHandled() }.isFailure)
        storage.failWrite = false
        assertFalse(journal.completeCleanShutdown())
        assertEquals(mapOf("old" to old), storage.saved)
        assertTrue(storage.active)
        assertEquals(listOf(old), ActiveSessionJournal(storage, this).beginRun())
    }
}
