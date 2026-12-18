package me.avinas.tempo.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import me.avinas.tempo.data.local.StatsHistoryChanges
import me.avinas.tempo.data.local.StatsHistoryChanges.Change

/**
 * Experimental consumer for one cache and one history change feed. Not wired
 * into the production repository until database and import benchmarks pass.
 * Archive notifications must never be collapsed into event-only notifications.
 */
internal class StatsHistoryInvalidator(
    private val cache: StatsResultCache,
    private val consume: suspend ((Change) -> Unit) -> Change,
) {
    constructor(cache: StatsResultCache, changes: StatsHistoryChanges) :
        this(cache, changes::consume)

    suspend fun onEventWrite() {
        try {
            consume { change ->
                when (change) {
                    is Change.Range -> cache.invalidateHistoryRange(change.first, change.last)
                    Change.None, Change.Unknown -> cache.invalidateAll()
                }
            }
        } catch (cancelled: CancellationException) {
            cache.invalidateAll()
            throw cancelled
        } catch (failure: Exception) {
            cache.invalidateAll()
            throw failure
        }
    }

    fun onArchiveWrite() {
        cache.invalidateAll()
    }

    /**
     * Invalidate before emitting. Debounce the two sources separately so a burst
     * of live events can never hide an archive notification.
     * The owner must collect continuously. Any termination clears the cache,
     * including upstream errors and cancellation during the debounce window.
     */
    @OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observe(eventWrites: Flow<Boolean>, archiveWrites: Flow<Boolean>): Flow<Unit> =
        merge(
            eventWrites.onEach { onEventWrite() }.debounce(120).map { Unit },
            archiveWrites.onEach { onArchiveWrite() }.debounce(120).map { Unit },
        ).onCompletion { cache.invalidateAll() }
}
