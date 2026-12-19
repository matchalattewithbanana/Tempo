package me.avinas.tempo.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PendingSessionFinalizationsTest {
    private fun session(id: String) = PlaybackSession(
        packageName = "player",
        title = "Track",
        artist = "Artist",
        album = null,
        sessionId = id,
        accumulatedPositionMs = 60_000L
    )

    @Test
    fun cancelledFinalizationRemainsInShutdownSnapshot() = runTest {
        val pending = PendingSessionFinalizations()
        val ended = session("ended")
        val active = session("active")
        assertTrue(pending.register(ended))
        val gate = CompletableDeferred<Unit>()
        val save = launch {
            gate.await()
            pending.complete(ended)
        }
        runCurrent()
        save.cancelAndJoin()

        val snapshot = pending.including(listOf(active))
            .associate { it.sessionId to it.recoverySnapshot() }
        assertEquals(setOf("ended", "active"), snapshot.keys)
        assertEquals(60_000L, snapshot.getValue("ended").totalPlayedMs)
    }

    @Test
    fun duplicateRequestsAndOverlappingSnapshotsDoNotDuplicateSessions() {
        val pending = PendingSessionFinalizations()
        val ended = session("ended")
        assertTrue(pending.register(ended))
        assertFalse(pending.register(ended))
        assertEquals(listOf(ended), pending.including(listOf(ended)))
    }

    @Test
    fun acknowledgedFinalizationIsRemovedWithoutRemovingOtherPendingSessions() {
        val pending = PendingSessionFinalizations()
        val completed = session("completed")
        val unfinished = session("unfinished")
        pending.register(completed)
        pending.register(unfinished)
        pending.complete(completed)

        assertEquals(listOf(unfinished), pending.including(emptyList()))
    }
}
