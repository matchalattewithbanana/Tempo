package me.avinas.tempo.ui.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionFailuresTest {
    @Test
    fun failingSectionDoesNotPreventIndependentPublication() = runTest {
        val failures = HomeSectionFailures()
        var published = false
        supervisorScope {
            launch { failures.capture { error("summary failed") } }
            launch { failures.capture { published = true } }
        }
        assertTrue(published)
        assertEquals(
            "summary failed",
            runCatching {
                failures.throwIfFailed()
            }.exceptionOrNull()?.message
        )
    }

    @Test
    fun cancellationIsNotRecordedAsSectionFailure() = runTest {
        val failures = HomeSectionFailures()
        val failure = runCatching {
            failures.capture { throw CancellationException("navigation") }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        failures.throwIfFailed()
    }
}
