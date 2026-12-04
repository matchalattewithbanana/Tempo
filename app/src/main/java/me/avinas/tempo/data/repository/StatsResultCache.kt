package me.avinas.tempo.data.repository

import java.util.LinkedHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Owns result retention and in-flight requests. A single short monitor protects
 * cache lookup, leader election, publication and invalidation; no query or await
 * runs inside it. Each string key must identify one consistent result type.
 */
internal class StatsResultCache(
    private val maxEntries: Int,
    private val ttlMillis: Long,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    init {
        require(maxEntries > 0)
        require(ttlMillis > 0)
    }

    private data class Entry(val value: Any?, val storedAt: Long)
    private val lock = Any()
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val flights = mutableMapOf<String, CompletableDeferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> getOrCompute(key: String, compute: suspend () -> T): T {
        while (true) {
            currentCoroutineContext().ensureActive()
            var ownsFlight = false
            val flight = synchronized(lock) {
                val cached = entries[key]
                if (cached != null) {
                    if (nowMillis() - cached.storedAt <= ttlMillis) return cached.value as T
                    entries.remove(key)
                }
                flights[key] ?: CompletableDeferred<Any?>().also {
                    flights[key] = it
                    ownsFlight = true
                }
            }

            if (!ownsFlight) {
                try {
                    return flight.await() as T
                } catch (cancelled: CancellationException) {
                    // Retry if only the producer was cancelled; never swallow our own cancellation.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }

            try {
                val value = compute()
                currentCoroutineContext().ensureActive()
                synchronized(lock) {
                    // An invalidation may have retired this flight while it was computing.
                    if (flights[key] === flight) {
                        entries[key] = Entry(value, nowMillis())
                        while (entries.size > maxEntries) {
                            entries.remove(entries.keys.first())
                        }
                    }
                }
                flight.complete(value)
                return value
            } catch (failure: Throwable) {
                retire(key, flight)
                flight.completeExceptionally(failure)
                throw failure
            } finally {
                retire(key, flight)
            }
        }
    }

    fun invalidateAll() {
        synchronized(lock) {
            entries.clear()
            flights.clear()
        }
    }

    fun invalidate(matches: (String) -> Boolean) {
        synchronized(lock) {
            entries.keys.removeAll(matches)
            flights.keys.removeAll(matches)
        }
    }

    private fun retire(key: String, flight: CompletableDeferred<Any?>) {
        synchronized(lock) {
            if (flights[key] === flight) flights.remove(key)
        }
    }
}
