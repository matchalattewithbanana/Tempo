package me.avinas.tempo.desktop

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLifecycleCoordinatorTest {
    private fun assertFailure(
        expected: Throwable,
        actual: Throwable?,
        vararg suppressed: Throwable
    ) {
        assertTrue(
            "Expected ${expected.javaClass.name}, but no exception was thrown",
            actual != null
        )
        actual!!
        assertEquals(expected.javaClass, actual.javaClass)
        assertEquals(expected.message, actual.message)
        assertSuppressedFailures(actual, suppressed.toList())
    }

    private fun assertSuppressedFailures(actual: Throwable, expected: List<Throwable>) {
        fun signature(failure: Throwable) = failure.javaClass to failure.message

        val expectedSignatures = expected.map(::signature)
        var current: Throwable? = actual
        var found = false
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            val suppressed = current.suppressed.map(::signature)
            if (suppressed.isNotEmpty()) {
                assertEquals(expectedSignatures, suppressed)
                found = true
            }
            val cause = current.cause
            current = cause?.takeIf { signature(it) == signature(actual) }
        }
        assertTrue("Expected suppressed failures: $expectedSignatures", expected.isEmpty() || found)
    }

    @Test
    fun failureAssertionsHandleRecoveredExceptionsWithoutIgnoringUnexpectedSuppressedFailures() {
        val original = IllegalStateException("primary")
        original.addSuppressed(IllegalArgumentException("cleanup"))
        val recovered = IllegalStateException("primary", original)
        assertFailure(
            IllegalStateException("primary"),
            recovered,
            IllegalArgumentException("cleanup")
        )
        assertTrue(
            runCatching {
                assertFailure(IllegalStateException("primary"), recovered)
            }.isFailure
        )
        assertTrue(
            runCatching {
                assertFailure(
                    IllegalStateException("primary"),
                    IllegalStateException("primary"),
                    IllegalArgumentException("cleanup")
                )
            }.isFailure
        )
        assertTrue(
            runCatching {
                assertFailure(
                    IllegalStateException("primary"),
                    recovered,
                    IllegalArgumentException("other")
                )
            }.isFailure
        )
        recovered.addSuppressed(IllegalArgumentException("unexpected"))
        assertTrue(
            runCatching {
                assertFailure(
                    IllegalStateException("primary"),
                    recovered,
                    IllegalArgumentException("cleanup")
                )
            }.isFailure
        )
    }

    @Test
    fun failedDeactivationStillShutsDownAndBlocksRestorationUntilRetryOrPair() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val calls = mutableListOf<String>()
        val dbFailure = IllegalStateException("database unavailable")
        val caught = runCatching {
            coordinator.unpair(
                deactivate = {
                    calls += "deactivate"
                    throw dbFailure
                },
                unregister = { calls += "unregister" },
                stop = { calls += "stop" }
            )
        }.exceptionOrNull()
        assertFailure(dbFailure, caught)
        assertEquals(listOf("deactivate", "unregister", "stop"), calls)
        coordinator.reconcile { calls += "restart" }
        assertFalse("restart" in calls)

        coordinator.unpair({}, {}, {})
        coordinator.reconcile { calls += "restart" }
        assertFalse("restart" in calls)
        coordinator.pair { calls += "pair" }
        coordinator.reconcile { calls += "restart" }
        assertEquals(listOf("deactivate", "unregister", "stop", "pair", "restart"), calls)
    }

    @Test
    fun allCleanupIsAttemptedAndOriginalFailureIsPreserved() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val dbFailure = IllegalStateException("db")
        val unregisterFailure = IllegalStateException("unregister")
        var stopped = false
        val failure = runCatching {
            coordinator.unpair({ throw dbFailure }, { throw unregisterFailure }, { stopped = true })
        }.exceptionOrNull()
        assertFailure(dbFailure, failure, unregisterFailure)
        assertTrue(stopped)
    }

    @Test
    fun failedPairDoesNotLiftGuard() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        coordinator.unpair({}, {}, {})
        runCatching { coordinator.pair { error("pair failed") } }
        var restarted = false
        coordinator.reconcile { restarted = true }
        assertFalse(restarted)
        coordinator.pair { }
        coordinator.reconcile { restarted = true }
        assertTrue(restarted)
    }

    @Test
    fun failedPairRollbackFinishesBeforeNewPairCanStart() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val rollbackStarted = CompletableDeferred<Unit>()
        val releaseRollback = CompletableDeferred<Unit>()
        val pairFailure = IllegalStateException("callback failed")
        var activeSession: String? = null
        val first = async {
            runCatching {
                coordinator.pair(rollback = {
                    rollbackStarted.complete(Unit)
                    releaseRollback.await()
                    activeSession = null
                }) {
                    activeSession = "old"
                    throw pairFailure
                }
            }.exceptionOrNull()
        }
        rollbackStarted.await()
        var secondStarted = false
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            coordinator.pair {
                secondStarted = true
                activeSession = "new"
            }
        }
        assertFalse(secondStarted)
        releaseRollback.complete(Unit)
        assertFailure(pairFailure, first.await())
        second.await()
        assertEquals("new", activeSession)
    }

    @Test
    fun failedPairRetainsOriginalErrorWhenRollbackFails() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val pairFailure = IllegalStateException("callback failed")
        val dbFailure = IllegalStateException("rollback database failed")
        val calls = mutableListOf<String>()
        val caught = runCatching {
            coordinator.pair(rollback = {
                DesktopLifecycleCoordinator.shutdown(
                    {
                        calls += "deactivate"
                        throw dbFailure
                    },
                    { calls += "unregister" },
                    { calls += "stop" }
                )
            }) { throw pairFailure }
        }.exceptionOrNull()
        assertFailure(pairFailure, caught, dbFailure)
        assertEquals(listOf("deactivate", "unregister", "stop"), calls)
        assertTrue(coordinator.needsCleanup())
        runCatching { coordinator.unpair({ throw dbFailure }, {}, {}) }
        assertTrue(coordinator.needsCleanup())
        coordinator.unpair({}, {}, {})
        assertFalse(coordinator.needsCleanup())
    }

    @Test
    fun pairCancellationRunsRollbackAndPreservesCancellation() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val entered = CompletableDeferred<Unit>()
        val cleanupFailure = IllegalStateException("rollback failed")
        val caught = CompletableDeferred<Throwable>()
        val job = launch {
            try {
                coordinator.pair(rollback = { throw cleanupFailure }) {
                    entered.complete(Unit)
                    CompletableDeferred<Unit>().await()
                }
            } catch (failure: Throwable) {
                caught.complete(failure)
                throw failure
            }
        }
        entered.await()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertSuppressedFailures(caught.await(), listOf(cleanupFailure))
        assertTrue(coordinator.needsCleanup())
        var restarted = false
        coordinator.reconcile { restarted = true }
        assertFalse(restarted)
    }

    @Test
    fun safetyShutdownRunsAfterPairFailsBeforeCreatingSession() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        var running = true
        var restarted = false
        runCatching { coordinator.pair { error("session creation failed") } }
        assertFalse(coordinator.needsCleanup())
        coordinator.reconcile(safety = { running = false }) { restarted = true }
        assertFalse(running)
        assertFalse(restarted)
        coordinator.pair { }
        coordinator.reconcile(safety = {}) { restarted = true }
        assertTrue(restarted)
    }

    @Test
    fun successfulPairClearsPreviousCleanupFailure() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        runCatching {
            coordinator.pair(rollback = { error("cleanup failed") }) { error("pair failed") }
        }
        assertTrue(coordinator.needsCleanup())
        coordinator.pair { }
        assertFalse(coordinator.needsCleanup())
    }

    @Test
    fun cancellationDuringUnpairStillCleansUpAndPropagates() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val job = launch {
            coordinator.unpair(
                {
                    entered.complete(Unit)
                    release.await()
                },
                { calls += "unregister" },
                { calls += "stop" }
            )
            calls += "returned"
        }
        entered.await()
        job.cancel()
        release.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf("unregister", "stop"), calls)
        coordinator.reconcile { calls += "restart" }
        assertFalse("restart" in calls)
    }

    @Test
    fun reconciliationQueuedBehindUnpairCannotRestart() = runBlocking {
        val coordinator = DesktopLifecycleCoordinator()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val unpair = async {
            coordinator.unpair({
                entered.complete(Unit)
                release.await()
            }, {}, {})
        }
        entered.await()
        var restarted = false
        val reconcile = launch { coordinator.reconcile { restarted = true } }
        release.complete(Unit)
        unpair.await()
        reconcile.join()
        assertFalse(restarted)
    }
}
