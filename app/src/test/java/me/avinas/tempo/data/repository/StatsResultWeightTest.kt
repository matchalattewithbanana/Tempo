package me.avinas.tempo.data.repository

import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.stats.ArtistDetails
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsResultWeightTest {
    @Test
    fun artistDetailIncludesNestedGenreLists() {
        val artist = Artist(name = "Artist", imageUrl = null, genres = List(20) { "genre $it" })
        val details = ArtistDetails(
            artist = artist,
            listenersCount = null,
            personalPlayCount = 0,
            personalTotalTimeMs = 0,
            firstDiscovery = null,
            topSongs = emptyList(),
            topGenres = artist.genres.take(5)
        )
        assertEquals(26, estimateStatsResultWeight(details))
        assertEquals(
            1,
            estimateStatsResultWeight(
                details.copy(artist = artist.copy(genres = emptyList()), topGenres = emptyList())
            )
        )
    }
}
