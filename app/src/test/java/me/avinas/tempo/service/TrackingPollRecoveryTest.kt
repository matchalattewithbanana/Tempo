package me.avinas.tempo.service

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class TrackingPollRecoveryTest {
    @Test
    fun `failed poll waits before retrying and a later poll can succeed`() {
        val failure = IllegalStateException("controller snapshot unavailable")
        var reported: Exception? = null
        val retry = trackingPollInterval(2_000L, { throw failure }) { reported = it }

        assertEquals(2_000L, retry)
        assertSame(failure, reported)
        val nextInterval = trackingPollInterval(2_000L, { 1_500L }) {
            fail("unexpected failure")
        }
        assertEquals(1_500L, nextInterval)
    }

    @Test
    fun `cancellation is propagated instead of retried`() {
        val cancellation = CancellationException("stopped")
        try {
            trackingPollInterval(2_000L, { throw cancellation }) { fail("unexpected retry") }
            fail("cancellation must propagate")
        } catch (caught: CancellationException) {
            assertSame(cancellation, caught)
        }
    }
}
