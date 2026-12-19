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
import me.avinas.tempo.data.local.dao.StatsDao
import me.avinas.tempo.data.local.dao.TrackDao
import me.avinas.tempo.data.stats.TopAlbum
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.data.stats.TopTrack

class TrackArtworkRepository @Inject constructor(
    private val tracks: TrackDao,
    private val stats: StatsDao
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeArtists(artistIds: Flow<Set<Long>>): Flow<Map<Long, String?>> =
        artistIds.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                val batches = ids.sorted().chunked(400).map { batch ->
                    stats.observeArtistArtwork(batch).retryArtworkObservation()
                }
                combine(batches) { observed ->
                    val urls = observed.flatMap { it }.associate { it.artistId to it.artworkUrl }
                    ids.associateWith(urls::get)
                }
            }
        }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(trackIds: Flow<Set<Long>>): Flow<Map<Long, String?>> =
        trackIds.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                val batches = ids.sorted().chunked(400).map { batch ->
                    tracks.observeArtwork(batch).retryArtworkObservation()
                }
                combine(batches) { observed ->
                    val urls = observed.flatMap { it }.associate { it.trackId to it.artworkUrl }
                    // An observed deletion or cleared URL must replace the cached image.
                    ids.associateWith(urls::get)
                }
            }
        }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeAlbums(
        keys: Flow<Set<AlbumArtworkKey>>
    ): Flow<Map<AlbumArtworkKey, String?>> = keys.distinctUntilChanged().flatMapLatest { albums ->
        if (albums.isEmpty()) {
            flowOf(emptyMap())
        } else {
            val batches = albums.map {
                it.title
            }.distinct().sorted().chunked(400).map { titles ->
                tracks.observeAlbumArtwork(titles).retryArtworkObservation()
            }
            combine(batches) { observed ->
                observed.flatMap { it }.mapNotNull { row ->
                    val key = AlbumArtworkKey(row.album, row.artist)
                    if (key in albums) key to row.artworkUrl else null
                }.toMap()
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

internal fun TopArtist.withCurrentArtwork(artwork: Map<Long, String?>): TopArtist {
    val id = artistId ?: return this
    return if (artwork.containsKey(id) && artwork[id] != imageUrl) {
        copy(imageUrl = artwork[id])
    } else {
        this
    }
}

internal data class AlbumArtworkKey(val title: String, val artist: String)

internal val TopAlbum.artworkKey: AlbumArtworkKey
    get() = AlbumArtworkKey(album, artist)

internal fun TopAlbum.withCurrentArtwork(artwork: Map<AlbumArtworkKey, String?>): TopAlbum {
    val key = artworkKey
    return if (key in artwork &&
        artwork[key] != albumArtUrl
    ) {
        copy(albumArtUrl = artwork[key])
    } else {
        this
    }
}

private fun <T> Flow<T>.retryArtworkObservation(): Flow<T> =
    distinctUntilChanged().retryWhen { failure, attempt ->
        if (failure !is Exception || failure is CancellationException) return@retryWhen false
        delay(1_000L shl attempt.coerceAtMost(5).toInt())
        true
    }
