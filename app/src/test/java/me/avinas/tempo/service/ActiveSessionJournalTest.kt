package me.avinas.tempo.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ActiveSessionJournalTest {
    private fun state(id: String) = SessionState(
        sessionId = id, packageName = "player", trackId = 1L,
        trackTitle = "Song", trackArtist = "Artist", trackAlbum = null,
        startTimestamp = 1L, lastResumeTimestamp = 1L, totalPlayedMs = 60_000L,
        isPlaying = false, pauseCount = 0, estimatedDurationMs = null
    )

    private class Storage(initial: Map<String, SessionState>) : SessionJournalStorage {
        var saved = initial
        var active = true
        var failWrite = false
        var failMarker = false
        var writes = 0
        override suspend fun saveSessions(sessions: Map<String, SessionState>) {
            check(!failWrite)
            saved = sessions.toMap()
            writes++
        }
        override suspend fun loadSessions() = saved.values.toList()
        override suspend fun clearSessions() = saveSessions(emptyMap())
        override suspend fun markServiceActive() {
            check(!failMarker)
            active = true
        }
        override suspend fun markServiceInactive() {
            active = false
        }
        override suspend fun wasUncleanShutdown() = active
    }

    @Test fun activePlaybackCheckpointsProgressWithinTenSeconds() = runTest {
        val storage = Storage(emptyMap())
        val journal = ActiveSessionJournal(storage, backgroundScope)
        val clock = object : PlaybackClock {
            override fun wallTimeMillis() = 1_700_000_000_000L + testScheduler.currentTime

            override fun elapsedTimeMillis() = testScheduler.currentTime
        }
        val session =
            PlaybackSession("player", "Song", "Artist", null, clock = clock, isPlaying = true)
        journal.ensureAutoSave { listOf(session) }
        runCurrent()
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(10_000L, storage.saved.getValue(session.sessionId).totalPlayedMs)
        journal.cancelAutoSave()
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

    @Test fun cleanStartupAndUnchangedCheckpointsDoNotRewriteJournal() = runTest {
        val storage = Storage(emptyMap()).apply { active = false }
        val journal = ActiveSessionJournal(storage, this)
        assertTrue(journal.beginRun().isEmpty())
        assertTrue(journal.checkpoint(emptyList()))
        val writes = storage.writes
        assertTrue(journal.checkpoint(emptyList()))
        assertEquals(writes, storage.writes)
        journal.recoveryHandled()
        assertEquals(writes, storage.writes)
        assertTrue(journal.completeCleanShutdown())
        assertFalse(storage.active)
    }

    @Test
    fun idleCheckpointSamplesSessionsAfterAcquiringLock() = runTest {
        val gate = CompletableDeferred<Unit>()
        val storage = Storage(emptyMap())
        val journal = ActiveSessionJournal(storage, this) { gate.await() }
        val live = PlaybackSession(
            packageName = "player",
            title = "Song",
            artist = "Artist",
            album = null,
            sessionId = "live"
        )
        var sessions = emptyList<PlaybackSession>()
        val begin = launch { journal.beginRun() }
        runCurrent() // Hold the journal lock during initialization.

        journal.ensureAutoSave { sessions }
        runCurrent()
        val newSnapshot =
            launch { journal.checkpointSnapshot(mapOf("live" to live.recoverySnapshot())) }
        runCurrent() // Queue the new snapshot before the idle checkpoint.
        journal.stopAutoSaveAndCheckpoint { sessions }
        runCurrent() // Let the idle checkpoint contend for the lock while sessions is empty.
        sessions = listOf(live)
        gate.complete(Unit)
        begin.join()
        newSnapshot.join()
        runCurrent()

        assertEquals(setOf("live"), storage.saved.keys)
    }

    @Test fun failedActiveMarkerDoesNotRetireRecoveryRecords() = runTest {
        val old = state("old")
        val live = state("live")
        val storage = Storage(mapOf("old" to old))
        val journal = ActiveSessionJournal(storage, this)
        storage.failMarker = true
        assertTrue(runCatching { journal.beginRun() }.isFailure)
        assertEquals(mapOf("old" to old), storage.saved)
        storage.failMarker = false
        assertEquals(listOf(old), journal.beginRun())
        journal.checkpointSnapshot(mapOf("live" to live))
        assertEquals(setOf("old", "live"), storage.saved.keys)
    }
}
