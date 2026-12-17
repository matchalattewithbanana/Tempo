package me.avinas.tempo.data.repository

import me.avinas.tempo.data.stats.TopArtist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ArtistArtworkProjectionTest {
    private val artist = TopArtist(
        artistId = 7L,
        artist = "Artist",
        playCount = 13,
        totalTimeMs = 123_456L,
        uniqueTracks = 4,
        firstPlayed = 1L,
        lastPlayed = 2L,
        imageUrl = "old",
        rank = 3
    )

    @Test
    fun imageUpdatePreservesAllRankingFields() {
        assertEquals(
            artist.copy(imageUrl = "new"),
            artist.withCurrentArtwork(mapOf(7L to "new"))
        )
    }

    @Test
    fun explicitClearDiffersFromMissingObservation() {
        assertEquals(artist.copy(imageUrl = null), artist.withCurrentArtwork(mapOf(7L to null)))
        assertSame(artist, artist.withCurrentArtwork(mapOf(8L to "other")))
        assertSame(artist, artist.withCurrentArtwork(mapOf(7L to "old")))
    }

    @Test
    fun unidentifiedArtistKeepsItsExistingFallback() {
        val unidentified = artist.copy(artistId = null)
        assertSame(unidentified, unidentified.withCurrentArtwork(mapOf(7L to "new")))
    }
}
