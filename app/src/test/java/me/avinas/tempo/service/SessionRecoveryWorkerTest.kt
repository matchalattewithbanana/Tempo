package me.avinas.tempo.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SessionRecoveryWorkerTest {
    private fun state(id: String) = SessionState(
        sessionId = id, packageName = "player", trackId = 1L,
        trackTitle = "Song", trackArtist = "Artist", trackAlbum = null,
        startTimestamp = 1L, lastResumeTimestamp = 1L, totalPlayedMs = 60_000L,
        isPlaying = false, pauseCount = 0, estimatedDurationMs = null
    )

    private class Storage(initial: Map<String, SessionState>) : SessionJournalStorage {
        var saved = initial
        var active = true
        var failMarker = false
        override suspend fun saveSessions(sessions: Map<String, SessionState>) {
            saved = sessions.toMap()
        }

        override suspend fun loadSessions() = saved.values.toList()
        override suspend fun clearSessions() = saveSessions(emptyMap())
        override suspend fun markServiceActive() {
            check(!failMarker) { "marker unavailable" }
            active = true
        }

        override suspend fun markServiceInactive() {
            active = false
        }

        override suspend fun wasUncleanShutdown() = active
    }

    @Test
    fun retriesPartialRecoveryWithoutLosingOldOrLiveSessions() = runTest {
        val old = listOf(state("first"), state("second"))
        val live = state("live")
        val storage = Storage(old.associateBy { it.sessionId })
        val journal = ActiveSessionJournal(storage, this)
        val worker = SessionRecoveryWorker(this, retryDelayMs = 100)
        val saved = mutableSetOf<String>()
        var queueReadable = false
        var failures = 0
        var attempts = 0
        worker.start(onFailure = { failures++ }) {
            attempts++
            for (session in journal.beginRun()) {
                if (session.sessionId in saved) continue
                if (session.sessionId == "second") check(queueReadable)
                saved.add(session.sessionId)
            }
            journal.recoveryHandled()
        }
        runCurrent()
        journal.checkpointSnapshot(mapOf("live" to live))
        assertEquals(setOf("first", "second", "live"), storage.saved.keys)
        assertEquals(setOf("first"), saved)
        assertEquals(1, failures)

        queueReadable = true
        advanceTimeBy(100)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(setOf("first", "second"), saved)
        assertEquals(mapOf("live" to live), storage.saved)
        advanceTimeBy(500)
        runCurrent()
        assertEquals(2, attempts)
    }

    @Test
    fun retriesFailedBeginRunWithoutLosingJournal() = runTest {
        val old = state("old")
        val storage = Storage(mapOf("old" to old)).apply { failMarker = true }
        val journal = ActiveSessionJournal(storage, this)
        var attempts = 0
        var failures = 0
        val recovered = mutableListOf<SessionState>()
        SessionRecoveryWorker(this, retryDelayMs = 100).start({ failures++ }) {
            attempts++
            recovered.addAll(journal.beginRun())
            journal.recoveryHandled()
        }
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(1, failures)
        assertTrue(recovered.isEmpty())
        assertEquals(mapOf("old" to old), storage.saved)
        assertTrue(storage.active)

        storage.failMarker = false
        advanceTimeBy(100)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(listOf(old), recovered)
        assertTrue(storage.saved.isEmpty())
        advanceTimeBy(500)
        runCurrent()
        assertEquals(2, attempts)
    }

    @Test
    fun duplicateStartsAndShutdownCannotRunAnotherAttempt() = runTest {
        val storage = Storage(mapOf("old" to state("old")))
        val lifecycle = Job(coroutineContext[Job])
        val scope = CoroutineScope(coroutineContext + lifecycle)
        val journal = ActiveSessionJournal(storage, scope)
        val worker = SessionRecoveryWorker(scope, retryDelayMs = 100)
        var attempts = 0
        val recover: suspend () -> Unit = {
            journal.beginRun()
            attempts++
            error("queue unreadable")
        }
        worker.start({}, recover)
        worker.start({}, recover)
        runCurrent()
        assertEquals(1, attempts)
        lifecycle.cancelAndJoin()
        assertFalse(journal.completeCleanShutdown())
        assertEquals(setOf("old"), storage.saved.keys)
        assertTrue(storage.active)
        worker.start({}, recover)
        advanceTimeBy(500)
        runCurrent()
        assertEquals(1, attempts)
    }

    @Test
    fun shutdownWaitsForInFlightRecoveryBeforeJournalFinalization() = runTest {
        val storage = Storage(mapOf("old" to state("old")))
        val lifecycle = Job(coroutineContext[Job])
        val scope = CoroutineScope(coroutineContext + lifecycle)
        val journal = ActiveSessionJournal(storage, scope)
        val entered = CompletableDeferred<Unit>()
        var finished = false
        SessionRecoveryWorker(scope, retryDelayMs = 100).start({}) {
            journal.beginRun()
            try {
                entered.complete(Unit)
                awaitCancellation()
            } finally {
                finished = true
            }
        }
        entered.await()
        lifecycle.cancelAndJoin()
        assertTrue(finished)
        assertFalse(journal.completeCleanShutdown())
        assertEquals(setOf("old"), storage.saved.keys)
    }

    @Test
    fun cancellationIsNotRetriedOrReportedAsFailure() = runTest {
        var attempts = 0
        var failures = 0
        SessionRecoveryWorker(this, retryDelayMs = 100).start({ failures++ }) {
            attempts++
            throw CancellationException("shutdown")
        }
        runCurrent()
        advanceTimeBy(500)
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(0, failures)
    }
}
