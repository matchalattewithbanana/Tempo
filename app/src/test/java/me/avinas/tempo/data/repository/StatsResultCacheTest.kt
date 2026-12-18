package me.avinas.tempo.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class StatsResultCacheTest {
    @Test
    fun concurrentReadersShareOneComputation() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            cache.getOrCompute("today") {
                calls++
                gate.await()
                42
            }
        }
        runCurrent()
        val second = async {
            cache.getOrCompute("today") {
                calls++
                -1
            }
        }
        runCurrent()
        gate.complete(Unit)
        assertEquals(42, first.await())
        assertEquals(42, second.await())
        assertEquals(1, calls)
    }

    @Test
    fun retiredProducerCannotOverwriteFreshResult() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val gate = CompletableDeferred<Unit>()
        val old = async {
            cache.getOrCompute("today") {
                gate.await()
                1
            }
        }
        runCurrent()
        cache.invalidateAll()
        // Keep the key's result type consistent even in JUnit overload resolution.
        val fresh = cache.getOrCompute<Int>("today") { 2 }
        assertEquals(2, fresh)
        gate.complete(Unit)
        assertEquals(fresh, old.await())
        val retained = cache.getOrCompute<Int>("today") { -1 }
        assertEquals(fresh, retained)
    }

    @Test
    fun selectiveInvalidationRetainsOtherEntries() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        cache.getOrCompute("totals_TODAY") { 1 }
        cache.getOrCompute("totals_THIS_YEAR") { 2 }
        cache.invalidate { it.endsWith("TODAY") }
        assertEquals(3, cache.getOrCompute("totals_TODAY") { 3 })
        assertEquals(2, cache.getOrCompute("totals_THIS_YEAR") { -1 })
    }

    @Test
    fun ttlAndLruDoNotRetainUnboundedEntries() = runTest {
        var now = 0L
        val cache = StatsResultCache(2, 100) { now }
        cache.getOrCompute("a") { 1 }
        cache.getOrCompute("b") { 2 }
        assertEquals(1, cache.getOrCompute("a") { -1 })
        cache.getOrCompute("c") { 3 }
        assertEquals(4, cache.getOrCompute("b") { 4 })
        now = 101
        assertEquals(5, cache.getOrCompute("b") { 5 })
    }

    @Test
    fun expiredRecentlyAccessedEntryDoesNotEvictFreshOlderEntry() = runTest {
        var now = 0L
        val cache = StatsResultCache(2, 10) { now }
        cache.getOrCompute("expired") { 1 }
        now = 5
        cache.getOrCompute("fresh") { 2 }
        now = 6
        assertEquals(1, cache.getOrCompute("expired") { -1 })
        now = 11
        cache.getOrCompute("new") { 3 }
        assertEquals(2, cache.getOrCompute("fresh") { -1 })
        assertEquals(3, cache.getOrCompute("new") { -1 })
    }

    @Test
    fun expiredWeightIsReclaimedBeforeEvictingFreshResults() = runTest {
        var now = 0L
        val cache =
            StatsResultCache(10, 10, maxWeight = 5, weigh = ::estimateStatsResultWeight) { now }
        cache.getOrCompute("expired") { listOf(1, 2, 3) }
        now = 5
        cache.getOrCompute("fresh") { listOf(4, 5) }
        now = 6
        cache.getOrCompute("expired") { emptyList<Int>() }
        now = 11
        cache.getOrCompute("new") { listOf(6, 7, 8) }
        assertEquals(listOf(4, 5), cache.getOrCompute("fresh") { emptyList<Int>() })
        assertEquals(listOf(6, 7, 8), cache.getOrCompute("new") { emptyList<Int>() })
    }

    @Test
    fun cancellationDoesNotPoisonKey() = runTest {
        val cache = StatsResultCache(2, 100) { testScheduler.currentTime }
        val gate = CompletableDeferred<Unit>()
        val leader = async {
            cache.getOrCompute("a") {
                gate.await()
                1
            }
        }
        runCurrent()
        val follower = async { cache.getOrCompute("a") { 2 } }
        runCurrent()
        leader.cancel()
        assertEquals(2, follower.await())
        assertEquals(2, cache.getOrCompute("a") { -1 })
    }

    @Test
    fun weightedBudgetEvictsLeastRecentAndDoesNotRetainOversizedResults() = runTest {
        val cache =
            StatsResultCache(10, 1_000, maxWeight = 5, weigh = ::estimateStatsResultWeight) {
                testScheduler.currentTime
            }
        val a = listOf(1, 2, 3)
        val b = listOf(4, 5, 6)
        cache.getOrCompute("a") { a }
        cache.getOrCompute("b") { b }
        assertEquals(b, cache.getOrCompute("b") { emptyList<Int>() })
        assertEquals(listOf(7), cache.getOrCompute("a") { listOf(7) })
        val oversized = (1..6).toList()
        assertEquals(oversized, cache.getOrCompute("large") { oversized })
        assertEquals(listOf(8), cache.getOrCompute("large") { listOf(8) })
    }

    @Test
    fun invalidatingAndExpiringEntriesReturnsTheirWeightBudget() = runTest {
        var now = 0L
        val cache =
            StatsResultCache(10, 10, maxWeight = 4, weigh = ::estimateStatsResultWeight) { now }
        cache.getOrCompute("old") { listOf(1, 2, 3) }
        cache.invalidate { it == "old" }
        cache.getOrCompute("a") { listOf(4, 5) }
        cache.getOrCompute("b") { listOf(6, 7) }
        assertEquals(listOf(4, 5), cache.getOrCompute("a") { emptyList<Int>() })
        now = 11
        assertEquals(listOf(8), cache.getOrCompute("a") { listOf(8) })
        cache.getOrCompute("c") { listOf(9, 10, 11) }
        assertEquals(listOf(8), cache.getOrCompute("a") { emptyList<Int>() })
    }

    @Test
    fun invalidatedWaiterCanReadFreshValueBeforeOldQueryFinishes() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val slow = CompletableDeferred<Unit>()
        val old = async {
            cache.getOrCompute("today") {
                slow.await()
                1
            }
        }
        runCurrent()
        val waiter = async { cache.getOrCompute("today") { 2 } }
        runCurrent()
        cache.invalidate { it == "today" }
        runCurrent()
        assertEquals(2, waiter.await())
        slow.complete(Unit)
        assertEquals(2, old.await())
    }

    @Test
    fun invalidationDoesNotRetireUnrelatedFlight() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val slow = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            cache.getOrCompute("year") {
                calls++
                slow.await()
                8
            }
        }
        runCurrent()
        val waiter = async {
            cache.getOrCompute("year") {
                calls++
                9
            }
        }
        runCurrent()
        cache.invalidate { it == "today" }
        slow.complete(Unit)
        assertEquals(8, first.await())
        assertEquals(8, waiter.await())
        assertEquals(1, calls)
    }

    @Test
    fun historyRangeInvalidationRetainsDisjointPeriodsAndRetiresUnboundedResults() = runTest {
        val cache = StatsResultCache(10, 1_000) { testScheduler.currentTime }
        val october = StatsHistoryWindow(100, 199)
        val november = StatsHistoryWindow(200, 299)
        val live = StatsHistoryWindow(start = 300)
        cache.getOrCompute("period", october) { 1 }
        cache.getOrCompute("period", november) { 2 }
        cache.getOrCompute("live", live) { 3 }
        cache.getOrCompute("all") { 4 }

        cache.invalidateHistoryRange(199, 200)
        assertEquals(5, cache.getOrCompute("period", october) { 5 })
        assertEquals(6, cache.getOrCompute("period", november) { 6 })
        assertEquals(3, cache.getOrCompute("live", live) { -1 })
        assertEquals(7, cache.getOrCompute("all") { 7 })
        cache.invalidateHistoryRange(400, 400)
        assertEquals(8, cache.getOrCompute("live", live) { 8 })
        assertEquals(5, cache.getOrCompute("period", october) { -1 })
        cache.invalidate { it == "period" }
        assertEquals(9, cache.getOrCompute("period", october) { 9 })
        assertEquals(10, cache.getOrCompute("period", november) { 10 })
    }

    @Test
    fun affectedFlightRetriesWhileDisjointFlightKeepsItsResult() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val oldWindow = StatsHistoryWindow(100, 200)
        val recentWindow = StatsHistoryWindow(start = 300)
        val gate = CompletableDeferred<Unit>()
        val old = async {
            cache.getOrCompute("old", oldWindow) {
                gate.await()
                1
            }
        }
        val recent = async {
            cache.getOrCompute("recent", recentWindow) {
                gate.await()
                8
            }
        }
        runCurrent()
        val waiter = async { cache.getOrCompute("old", oldWindow) { 2 } }
        val recentWaiter = async { cache.getOrCompute("recent", recentWindow) { -1 } }
        runCurrent()
        cache.invalidateHistoryRange(150, 150)
        runCurrent()
        assertEquals(2, waiter.await())
        gate.complete(Unit)
        assertEquals(2, old.await())
        assertEquals(8, recent.await())
        assertEquals(8, recentWaiter.await())
    }

    @Test
    fun extremeAndInvalidBoundsRemainConservative() {
        val min = StatsHistoryWindow(end = Long.MIN_VALUE)
        val max = StatsHistoryWindow(start = Long.MAX_VALUE)
        assertEquals(true, min.intersects(Long.MIN_VALUE, Long.MIN_VALUE))
        assertEquals(false, min.intersects(0, Long.MAX_VALUE))
        assertEquals(true, max.intersects(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(false, max.intersects(Long.MIN_VALUE, 0))
        assertEquals(true, max.intersects(2, 1))
        assertEquals(true, StatsHistoryWindow(9, 1).intersects(0, 0))
    }

    @Test
    fun memoryTrimReleasesRetainedResultsAndWeightBudget() = runTest {
        val cache = StatsResultCache(4, 1_000, maxWeight = 4, weigh = ::estimateStatsResultWeight) {
            testScheduler.currentTime
        }
        cache.getOrCompute("old") { listOf(1, 2, 3, 4) }
        cache.releaseRetainedResults()

        cache.getOrCompute("new") { listOf(5, 6, 7) }
        assertEquals(listOf(8), cache.getOrCompute("old") { listOf(8) })
        assertEquals(listOf(5, 6, 7), cache.getOrCompute("new") { emptyList<Int>() })
    }

    @Test
    fun memoryTrimDoesNotCancelReadersOrRetainPreTrimComputation() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val leader = async {
            cache.getOrCompute("year") {
                calls++
                gate.await()
                42
            }
        }
        runCurrent()
        val follower = async {
            cache.getOrCompute("year") {
                calls++
                -1
            }
        }
        runCurrent()
        cache.releaseRetainedResults()
        gate.complete(Unit)

        assertEquals(42, leader.await())
        assertEquals(42, follower.await())
        assertEquals(1, calls)
        assertEquals(43, cache.getOrCompute("year") { 43 })
        assertEquals(43, cache.getOrCompute("year") { -1 })
    }

    @Test
    fun trimDoesNotAffectPostTrimFlightsOrDataInvalidation() = runTest {
        val cache = StatsResultCache(4, 1_000) { testScheduler.currentTime }
        val slow = CompletableDeferred<Unit>()
        val old = async {
            cache.getOrCompute("today") {
                slow.await()
                1
            }
        }
        runCurrent()
        cache.releaseRetainedResults()
        cache.invalidateAll()
        assertEquals(2, cache.getOrCompute<Int>("today") { 2 })
        slow.complete(Unit)
        assertEquals(2, old.await())
        assertEquals(2, cache.getOrCompute<Int>("today") { -1 })
    }

    @Test
    fun artistOrdersShareOneExpiryAndReserveTheirRetentionCost() = runTest {
        var now = 0L
        var reads = 0
        var sorts = 0
        val cache = StatsResultCache(
            maxEntries = 4,
            ttlMillis = 100,
            maxWeight = 16,
            weigh = ::estimateStatsResultWeight
        ) { now }

        suspend fun ranked(mode: SortBy): List<me.avinas.tempo.data.stats.TopArtist> {
            val snapshot = cache.getOrCompute("artist_ranking") {
                reads++
                val canonical = listOf(
                    me.avinas.tempo.data.stats.TopArtist(
                        artist = "Artist $reads",
                        playCount = reads,
                        totalTimeMs = 60_000L,
                        uniqueTracks = 1,
                        firstPlayed = 1L,
                        lastPlayed = 2L
                    )
                )
                ArtistRankingSnapshot(canonical) { artists, _ ->
                    sorts++
                    artists.map { it.copy(rank = 1) }
                }
            }
            assertEquals(4, estimateStatsResultWeight(snapshot))
            return snapshot.ranked(mode)
        }
        assertEquals(1, ranked(SortBy.PLAY_COUNT).single().playCount)
        now = 99
        assertEquals(1, ranked(SortBy.TOTAL_TIME).single().playCount)
        assertEquals(1, ranked(SortBy.TOTAL_TIME).single().playCount)
        assertEquals(1, reads)
        assertEquals(2, sorts)

        now = 101
        assertEquals(2, ranked(SortBy.TOTAL_TIME).single().playCount)
        assertEquals(2, ranked(SortBy.COMBINED_SCORE).single().playCount)
        assertEquals(2, reads)
        assertEquals(4, sorts)
    }
}
