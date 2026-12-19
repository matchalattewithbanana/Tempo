package me.avinas.tempo.data.remote.spotify

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class SpotifyRequestBudgetTest {
    @Test
    fun reservesOneAttemptAtTheExactTwoHourBoundary() {
        val clock = Clock()
        val budget = clock.budget()
        assertEquals(0L, budget.reserve())
        assertEquals(TWO_HOURS_MS, budget.reserve())
        clock.advance(TWO_HOURS_MS - 1)
        assertEquals(1L, budget.reserve())
        clock.advance(1)
        assertEquals(0L, budget.reserve())
    }

    @Test
    fun restartAndWallClockChangesDoNotResetTheBudget() {
        val clock = Clock()
        val original = clock.budget()
        assertEquals(0L, original.reserve())
        clock.advance(60_000L)
        assertEquals(TWO_HOURS_MS - 60_000L, clock.budget().reserve())
        clock.wall += TWO_HOURS_MS
        assertEquals(TWO_HOURS_MS - 60_000L, original.reserve())
        assertEquals(TWO_HOURS_MS - 60_000L, clock.budget().reserve())
    }

    @Test
    fun deviceRebootUsesThePersistedWallDeadline() {
        val clock = Clock()
        assertEquals(0L, clock.budget().reserve())
        clock.advance(120_000L)
        clock.elapsed = 10_000L
        clock.bootCount++
        assertEquals(TWO_HOURS_MS - 120_000L, clock.budget().reserve())
    }

    @Test
    fun retryAfterOnlyExtendsTheCooldown() {
        val clock = Clock()
        val budget = clock.budget()
        assertEquals(0L, budget.reserve())
        budget.extendForRetryAfter(60)
        assertEquals(TWO_HOURS_MS, budget.reserve())
        budget.extendForRetryAfter(10_800)
        clock.advance(TWO_HOURS_MS)
        assertEquals(3_600_000L, budget.reserve())
        assertEquals(3_600_000L, clock.budget().reserve())
    }

    @Test
    fun concurrentCallersShareOneReservation() {
        val budget = Clock().budget()
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val results = List(8) {
                executor.submit<Long> {
                    start.await()
                    budget.reserve()
                }
            }
            start.countDown()
            assertEquals(1, results.count { it.get(5, TimeUnit.SECONDS) == 0L })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun failedPersistenceBlocksTheRequest() {
        val clock = Clock()
        val budget =
            SpotifyRequestBudget({
                null
            }, { false }, { clock.wall }, { clock.elapsed }, clock.bootCount)
        assertEquals(TWO_HOURS_MS, budget.reserve())
        assertEquals(TWO_HOURS_MS, budget.reserve())
    }

    private class Clock {
        var wall = 1_000_000_000L
        var elapsed = 30_000L
        var bootCount = 7
        private var persistedDeadline: SpotifyQuotaDeadline? = null

        fun budget() = SpotifyRequestBudget(
            readDeadline = { persistedDeadline },
            writeDeadline = {
                persistedDeadline = it
                true
            },
            nowMs = { wall },
            elapsedMs = { elapsed },
            bootCount = bootCount
        )

        fun advance(ms: Long) {
            wall += ms
            elapsed += ms
        }
    }

    private companion object {
        const val TWO_HOURS_MS = 7_200_000L
    }
}
