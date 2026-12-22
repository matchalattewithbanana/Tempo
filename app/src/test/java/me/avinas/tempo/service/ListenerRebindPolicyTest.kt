package me.avinas.tempo.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListenerRebindPolicyTest {
    @Test
    fun `observed disconnect attempts recovery immediately and twice within one minute`() =
        runTest {
            val attempts = mutableListOf<Long>()
            ListenerRebindPolicy.run(shouldContinue = { true }) { attempts.add(currentTime) }

            assertEquals(listOf(0L, 15_000L, 60_000L), attempts)
        }

    @Test
    fun `connectivity and permission are checked before every request`() = runTest {
        val attempts = mutableListOf<Long>()
        ListenerRebindPolicy.run(shouldContinue = {
            attempts.isEmpty()
        }) { attempts.add(currentTime) }
        ListenerRebindPolicy.run(shouldContinue = { false }) { error("Unexpected rebind") }

        assertEquals(listOf(0L), attempts)
    }
}
