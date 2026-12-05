package me.avinas.tempo.data.repository

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
import me.avinas.tempo.data.local.dao.TrackDao
import me.avinas.tempo.data.stats.TopTrack

class TrackArtworkRepository @Inject constructor(private val tracks: TrackDao) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(trackIds: Flow<Set<Long>>): Flow<Map<Long, String?>> =
        trackIds.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                val batches = ids.sorted().chunked(400).map { batch ->
                    tracks.observeArtwork(batch)
                        .distinctUntilChanged()
                        .retryWhen { failure, attempt ->
                            if (failure !is Exception || failure is CancellationException) return@retryWhen false
                            delay(1_000L shl attempt.coerceAtMost(5).toInt())
                            true
                        }
                }
                combine(batches) { observed ->
                    val urls = observed.flatMap { it }.associate { it.trackId to it.artworkUrl }
                    // An observed deletion or cleared URL must replace the cached image.
                    ids.associateWith(urls::get)
                }
            }
        }.distinctUntilChanged()
}

internal fun TopTrack.withCurrentArtwork(artwork: Map<Long, String?>): TopTrack =
    if (artwork.containsKey(trackId) && artwork[trackId] != albumArtUrl) {
        copy(albumArtUrl = artwork[trackId])
    } else {
        this
    }
