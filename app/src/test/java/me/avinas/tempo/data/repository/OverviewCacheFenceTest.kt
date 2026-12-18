package me.avinas.tempo.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OverviewCacheFenceTest {
    @Test
    fun invalidationBetweenLookupsRetriesBothInputs() = runTest {
        val cache = StatsResultCache(10, 1_000) { testScheduler.currentTime }
        val sessionRead = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        var generation = 1
        var attempts = 0
        val overview = async {
            withOverviewFence(cache, "TODAY") {
                attempts++
                val sessions = cache.getOrCompute("overview_TODAY") { generation }
                if (attempts == 1) {
                    sessionRead.complete(Unit)
                    resume.await()
                }
                val totals = cache.getOrCompute("totals_TODAY") { generation }
                sessions to totals
            }
        }
        sessionRead.await()
        generation = 2
        cache.invalidateHistoryRange(0, 0)
        resume.complete(Unit)
        assertEquals(2 to 2, overview.await())
        assertEquals(2, attempts)
    }

    @Test
    fun fenceDoesNotEvictEntriesAtCapacity() = runTest {
        val cache = StatsResultCache(2, 1_000) { testScheduler.currentTime }
        cache.getOrCompute("first") { 1 }
        cache.getOrCompute("second") { 2 }

        assertEquals(3, withOverviewFence(cache, "TODAY") { 3 })
        assertEquals(1, cache.getOrCompute("first") { -1 })
        assertEquals(2, cache.getOrCompute("second") { -1 })
        assertEquals(4, cache.withInvalidationFence("fence", StatsHistoryWindow()) { 4 })
        assertEquals(5, cache.withInvalidationFence("fence", StatsHistoryWindow()) { 5 })
    }

    @Test
    fun fenceDoesNotExtendInputTtlsAndCancellationCleansUp() = runTest {
        var now = 0L
        val cache = StatsResultCache(10, 10) { now }
        suspend fun overview() = withOverviewFence(cache, "TODAY") {
            val sessions = cache.getOrCompute("overview_TODAY") { now }
            val totals = cache.getOrCompute("totals_TODAY") { now }
            sessions to totals
        }
        cache.getOrCompute("totals_TODAY") { now }
        now = 5
        assertEquals(5L to 0L, overview())
        now = 11
        assertEquals(5L to 11L, overview())

        val started = CompletableDeferred<Unit>()
        val blocked = async {
            withOverviewFence(cache, "TODAY") {
                started.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        }
        started.await()
        blocked.cancelAndJoin()
        assertTrue(blocked.isCancelled)
        runCurrent()
        assertEquals(5L to 11L, overview())
    }
}
