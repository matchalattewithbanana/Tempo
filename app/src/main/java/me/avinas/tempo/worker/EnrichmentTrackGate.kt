package me.avinas.tempo.worker

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Shared by periodic, immediate and bulk EnrichmentWorker runs in this process.
 * Serialize the same track (and rare stripe collisions) before taking a global
 * network permit. Waiting for a track must not occupy a scarce network slot.
 * Locks and permits are released on failure/cancellation. Work is re-read inside
 * the gate; explicit re-enrichment requests are not silently discarded.
 */
internal class EnrichmentTrackGate(maxConcurrent: Int = 2, stripeCount: Int = 64) {
    init {
        require(maxConcurrent > 0)
        require(stripeCount > 0)
    }
    private val stripes = Array(stripeCount) { Mutex() }
    private val permits = Semaphore(maxConcurrent)

    suspend fun <T> run(trackId: Long, block: suspend () -> T): T {
        val stripe = stripes[(trackId.hashCode() and Int.MAX_VALUE) % stripes.size]
        return stripe.withLock {
            permits.withPermit { block() }
        }
    }
}
