package me.avinas.tempo.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import me.avinas.tempo.data.local.StatsHistoryChanges.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class StatsHistoryInvalidatorTest {
    @Test
    fun eventEnvelopeRetainsDisjointWindowsButArchiveWriteClearsThem() = runTest {
        val cache = StatsResultCache(8, 1_000) { testScheduler.currentTime }
        val historical = StatsHistoryWindow(100, 200)
        val recent = StatsHistoryWindow(start = 300)
        val invalidator = StatsHistoryInvalidator(cache) { apply ->
            Change.Range(150, 150).also(apply)
        }
        cache.getOrCompute("historical", historical) { 1 }
        cache.getOrCompute("recent", recent) { 2 }
        invalidator.onEventWrite()
        assertEquals(3, cache.getOrCompute("historical", historical) { 3 })
        assertEquals(2, cache.getOrCompute("recent", recent) { -1 })
        invalidator.onArchiveWrite()
        assertEquals(4, cache.getOrCompute("recent", recent) { 4 })
    }

    @Test
    fun unknownAndEmptyNotificationsBothInvalidateConservatively() = runTest {
        val cache = StatsResultCache(8, 1_000) { testScheduler.currentTime }
        val recent = StatsHistoryWindow(start = 300)
        for (change in listOf(Change.Unknown, Change.None)) {
            val invalidator = StatsHistoryInvalidator(cache) { apply -> change.also(apply) }
            cache.getOrCompute("recent", recent) { 1 }
            invalidator.onEventWrite()
            assertEquals(2, cache.getOrCompute("recent", recent) { 2 })
            cache.invalidateAll()
        }
    }

    @Test
    fun cancellationAndTransactionFailureClearRetainedResultsAndPropagate() = runTest {
        val cache = StatsResultCache(8, 1_000) { testScheduler.currentTime }
        for (failure in listOf(
            CancellationException("cancelled"),
            IllegalStateException("database unavailable")
        )) {
            cache.getOrCompute("recent") { 1 }
            val invalidator = StatsHistoryInvalidator(cache) { throw failure }
            assertSame(failure, runCatching { invalidator.onEventWrite() }.exceptionOrNull())
            assertEquals(2, cache.getOrCompute("recent") { 2 })
            cache.invalidateAll()
        }
    }
}
