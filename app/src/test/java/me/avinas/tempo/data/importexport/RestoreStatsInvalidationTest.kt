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
    fun successInvalidatesThenNotifiesBeforeCallerStartsPostRestoreWork() = runTest {
        val order = mutableListOf<String>()
        val result =
            restoreWithStatsInvalidation({ order += "invalidate" }, { order += "notify" }) {
                order += "restore"
                42
            }
        order += "post-restore"
        assertEquals(42, result)
        assertEquals(listOf("restore", "invalidate", "notify", "post-restore"), order)
    }

    @Test
    fun failureAndCancellationAtCommitBoundaryStillInvalidateThenNotify() = runTest {
        for (failure in listOf(
            IllegalStateException("restore failed"),
            CancellationException("commit return cancelled")
        )) {
            val order = mutableListOf<String>()
            val caught = runCatching {
                restoreWithStatsInvalidation({ order += "invalidate" }, { order += "notify" }) {
                    order += "restore"
                    throw failure
                }
            }.exceptionOrNull()
            assertSame(failure, caught)
            assertEquals(listOf("restore", "invalidate", "notify"), order)
        }
    }

    @Test
    fun cancelledJobRunsNonSuspendingInvalidationThenNotification() = runTest {
        val entered = CompletableDeferred<Unit>()
        val blocked = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val job = launch {
            restoreWithStatsInvalidation({ order += "invalidate" }, { order += "notify" }) {
                order += "restore"
                entered.complete(Unit)
                blocked.await()
            }
        }
        runCurrent()
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf("restore", "invalidate", "notify"), order)
    }
}
