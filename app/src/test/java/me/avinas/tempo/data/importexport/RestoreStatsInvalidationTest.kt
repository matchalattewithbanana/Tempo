package me.avinas.tempo.data.importexport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RestoreStatsInvalidationTest {
    @Test
    fun successInvalidatesBeforeCallerStartsPostRestoreWork() = runTest {
        val order = mutableListOf<String>()
        val result = restoreWithStatsInvalidation({ order += "invalidate" }) {
            order += "restore"
            42
        }
        order += "post-restore"
        assertEquals(42, result)
        assertEquals(listOf("restore", "invalidate", "post-restore"), order)
    }

    @Test
    fun failureAndCancellationAtCommitBoundaryStillInvalidate() = runTest {
        for (failure in listOf(
            IllegalStateException("restore failed"),
            CancellationException("commit return cancelled")
        )) {
            var invalidations = 0
            val caught = runCatching {
                restoreWithStatsInvalidation({ invalidations++ }) { throw failure }
            }.exceptionOrNull()
            assertSame(failure, caught)
            assertEquals(1, invalidations)
        }
    }

    @Test
    fun cancelledJobRunsNonSuspendingInvalidation() = runTest {
        val entered = CompletableDeferred<Unit>()
        val blocked = CompletableDeferred<Unit>()
        var invalidations = 0
        val job = launch {
            restoreWithStatsInvalidation({ invalidations++ }) {
                entered.complete(Unit)
                blocked.await()
            }
        }
        runCurrent()
        entered.await()
        job.cancelAndJoin()
        assertEquals(1, invalidations)
    }
}
