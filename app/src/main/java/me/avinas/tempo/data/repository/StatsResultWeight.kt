package me.avinas.tempo.data.repository

import me.avinas.tempo.data.stats.AlbumDetails
import me.avinas.tempo.data.stats.ArtistDetails
import me.avinas.tempo.data.stats.PaginatedResult

/**
 * Cheap row-equivalent retention cost, not a byte measurement. Include the
 * nested collections in the largest detail models instead of charging them
 * one scalar slot. Long arithmetic prevents weight overflow.
 */
internal fun estimateStatsResultWeight(value: Any?): Int = when (value) {
    is AlbumDetails -> (1L + value.tracks.size).saturatingWeight()
    is ArtistDetails -> (
        1L + value.topSongs.size + value.topAlbums.size +
            value.topGenres.size + value.artist.genres.size +
            (value.moodSummary?.moodTags?.size ?: 0)
        ).saturatingWeight()
    is ArtistRankingSnapshot -> value.retainedWeight
    is PaginatedResult<*> -> value.items.size.coerceAtLeast(1)
    is Collection<*> -> value.size.coerceAtLeast(1)
    is Map<*, *> -> value.size.coerceAtLeast(1)
    is Array<*> -> value.size.coerceAtLeast(1)
    else -> 1
}

private fun Long.saturatingWeight(): Int = coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
