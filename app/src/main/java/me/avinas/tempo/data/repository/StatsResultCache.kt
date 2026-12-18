package me.avinas.tempo.data.repository

import java.util.LinkedHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Inclusive, conservative history dependency. Null denotes an unbounded endpoint. */
internal data class StatsHistoryWindow(val start: Long? = null, val end: Long? = null) {
    fun intersects(first: Long, last: Long): Boolean {
        // Invalid/unknown bounds must not exempt an entry from invalidation.
        if (first > last || (start != null && end != null && start > end)) return true
        return (start == null || last >= start) && (end == null || first <= end)
    }
}

/**
 * Owns result retention and in-flight requests. A single short monitor protects
 * cache lookup, leader election, publication and invalidation; no query or await
 * runs inside it. Each name/window key must identify one consistent result type.
 */
internal class StatsResultCache(
    private val maxEntries: Int,
    private val ttlMillis: Long,
    private val maxWeight: Int = maxEntries,
    private val weigh: (Any?) -> Int = { 1 },
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    init {
        require(maxEntries > 0)
        require(ttlMillis > 0)
        require(maxWeight > 0)
    }

    private data class Entry(val value: Any?, val storedAt: Long, val weight: Int)

    private val lock = Any()

    private data class Key(
        val name: String,
        val history: StatsHistoryWindow,
        val flightOnly: Boolean = false
    )

    private val entries = LinkedHashMap<Key, Entry>(16, 0.75f, true)
    private val flights = mutableMapOf<Key, CompletableDeferred<Any?>>()
    private var retainedWeight = 0L
    private var retentionEpoch = Any()

    suspend fun <T> getOrCompute(key: String, compute: suspend () -> T): T =
        getOrCompute(key, StatsHistoryWindow(), compute)

    suspend fun <T> getOrCompute(
        name: String,
        history: StatsHistoryWindow,
        compute: suspend () -> T
    ): T = computeWithFlight(name, history, flightOnly = false, compute = compute)

    /** Run under an invalidatable flight without retaining or evicting any result. */
    suspend fun <T> withInvalidationFence(
        name: String,
        history: StatsHistoryWindow,
        compute: suspend () -> T
    ): T = computeWithFlight(name, history, flightOnly = true, compute = compute)

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> computeWithFlight(
        name: String,
        history: StatsHistoryWindow,
        flightOnly: Boolean,
        compute: suspend () -> T
    ): T {
        val key = Key(name, history, flightOnly)
        while (true) {
            currentCoroutineContext().ensureActive()
            var ownsFlight = false
            var retentionAtStart: Any? = null
            val flight = synchronized(lock) {
                val cached = entries[key]
                if (cached != null) {
                    if (nowMillis() - cached.storedAt <= ttlMillis) return cached.value as T
                    removeEntry(key)
                }
                flights[key] ?: CompletableDeferred<Any?>().also {
                    flights[key] = it
                    ownsFlight = true
                    retentionAtStart = retentionEpoch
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
                val weight = if (flightOnly) 0 else weigh(value).coerceAtLeast(1)
                currentCoroutineContext().ensureActive()
                val published = synchronized(lock) {
                    // A retired flight must not return an invalidated result to its
                    // producer either. Retry against the new flight/cache generation.
                    if (flights[key] !== flight) {
                        false
                    } else {
                        if (!flightOnly && retentionAtStart === retentionEpoch &&
                            weight <= maxWeight
                        ) {
                            val now = nowMillis()
                            // Expired entries can be more recently accessed than valid
                            // ones. Reclaim them first rather than evicting useful data.
                            val iterator = entries.values.iterator()
                            while (iterator.hasNext()) {
                                val entry = iterator.next()
                                if (now - entry.storedAt > ttlMillis) {
                                    retainedWeight -= entry.weight
                                    iterator.remove()
                                }
                            }
                            removeEntry(key)
                            entries[key] = Entry(value, now, weight)
                            retainedWeight += weight
                            while (entries.size > maxEntries || retainedWeight > maxWeight) {
                                removeEntry(entries.keys.first())
                            }
                        }
                        // Publication linearizes here; completion outside the monitor
                        // avoids resuming arbitrary coroutines inside the cache lock.
                        flights.remove(key)
                        true
                    }
                }
                if (published) {
                    flight.complete(value)
                    return value
                }
                flight.cancel()
                // Invalidation does not cancel the caller's Job, so the loop can
                // attach to a replacement flight instead of returning stale data.
                continue
            } catch (failure: Throwable) {
                retire(key, flight)
                flight.completeExceptionally(failure)
                throw failure
            } finally {
                retire(key, flight)
            }
        }
    }

    /** Release retained values without retiring valid in-flight queries. */
    fun releaseRetainedResults() {
        synchronized(lock) {
            entries.clear()
            retainedWeight = 0
            retentionEpoch = Any()
        }
    }

    fun invalidateAll() {
        val retired = synchronized(lock) {
            entries.clear()
            retainedWeight = 0
            flights.values.toList().also { flights.clear() }
        }
        // Wake existing followers immediately, even if the old query is slow.
        retired.forEach { it.cancel() }
    }

    fun invalidate(matches: (String) -> Boolean) = invalidateKeys { matches(it.name) }

    /** Only use with an authoritative event-mutation envelope. */
    fun invalidateHistoryRange(first: Long, last: Long) =
        invalidateKeys { it.history.intersects(first, last) }

    private fun invalidateKeys(matches: (Key) -> Boolean) {
        val retired = synchronized(lock) {
            entries.keys.filter(matches).forEach(::removeEntry)
            flights.keys.filter(matches).mapNotNull { flights.remove(it) }
        }
        retired.forEach { it.cancel() }
    }

    /** Must be called while holding the monitor. */
    private fun removeEntry(key: Key) {
        entries.remove(key)?.let { retainedWeight -= it.weight }
    }

    private fun retire(key: Key, flight: CompletableDeferred<Any?>) {
        synchronized(lock) {
            if (flights[key] === flight) flights.remove(key)
        }
    }
}
