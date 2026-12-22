package me.avinas.tempo.service

import kotlinx.coroutines.delay

/** Retry a known disconnect even when the periodic health worker has not run yet. */
internal object ListenerRebindPolicy {
    private val retryDelaysMs = listOf(0L, 15_000L, 45_000L)

    suspend fun run(shouldContinue: () -> Boolean, request: () -> Unit) {
        for (delayMs in retryDelaysMs) {
            delay(delayMs)
            if (!shouldContinue()) return
            request()
        }
    }
}
