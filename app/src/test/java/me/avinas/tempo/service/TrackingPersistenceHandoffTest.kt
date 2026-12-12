package me.avinas.tempo.service

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrackingPersistenceHandoffTest {
    @Test fun replacementWaitsUntilPreviousPersistenceStops() = runTest {
        val handoff = TrackingPersistenceHandoff()
        val first = handoff.acquire()
        first.awaitPreviousRun()
        val second = handoff.acquire()
        val waiting = async { second.awaitPreviousRun() }
        runCurrent()
        assertFalse(waiting.isCompleted)
        first.finish()
        runCurrent()
        assertTrue(waiting.isCompleted)
        waiting.await()
        second.finish()
    }

    @Test fun abandonedIntermediateRunCannotUnblockLaterRunEarly() = runTest {
        val handoff = TrackingPersistenceHandoff()
        val first = handoff.acquire()
        val second = handoff.acquire()
        val third = handoff.acquire()
        second.finish()
        val waiting = async { third.awaitPreviousRun() }
        runCurrent()
        assertFalse(waiting.isCompleted)
        first.finish()
        waiting.await()
        third.finish()
    }
}
