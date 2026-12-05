package me.avinas.tempo.worker

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EnrichmentTrackGateTest {
    @Test
    fun sameTrackWaiterDoesNotOccupyGlobalPermit() = runTest {
        val gate = EnrichmentTrackGate(maxConcurrent = 2)
        val release = CompletableDeferred<Unit>()
        val first = launch { gate.run(1) { release.await() } }
        runCurrent()
        val same = async { gate.run(1) { 1 } }
        val other = async { gate.run(2) { 2 } }
        runCurrent()
        assertFalse(same.isCompleted)
        assertTrue(other.isCompleted)
        assertEquals(2, other.await())
        release.complete(Unit)
        first.join()
        assertEquals(1, same.await())
    }

    @Test
    fun globalLimitAndCancellationReleasePermits() = runTest {
        val gate = EnrichmentTrackGate(maxConcurrent = 2)
        val release = CompletableDeferred<Unit>()
        val one = launch { gate.run(1) { release.await() } }
        val two = launch { gate.run(2) { release.await() } }
        runCurrent()
        val three = async { gate.run(3) { 3 } }
        runCurrent()
        assertFalse(three.isCompleted)
        one.cancelAndJoin()
        assertEquals(3, three.await())
        release.complete(Unit)
        two.join()
        assertEquals(1, gate.run(1) { 1 })
    }
}
