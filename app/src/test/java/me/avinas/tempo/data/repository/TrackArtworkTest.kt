package me.avinas.tempo.data.repository

import me.avinas.tempo.data.stats.TopAlbum
import me.avinas.tempo.data.stats.TopTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TrackArtworkTest {
    private val track = TopTrack(
        trackId = 42L,
        title = "Track",
        artist = "Artist",
        album = "Album",
        albumArtUrl = "original",
        playCount = 7,
        totalTimeMs = 1_000L,
        firstPlayed = 1L,
        lastPlayed = 2L,
        rank = 3
    )

    @Test
    fun unobservedOrUnchangedArtworkKeepsTheOriginalTrack() {
        assertSame(track, track.withCurrentArtwork(mapOf(99L to null)))
        assertSame(track, track.withCurrentArtwork(mapOf(42L to "original")))
    }

    @Test
    fun updatedOrRemovedArtworkPreservesRankingAndListeningData() {
        assertEquals(
            track.copy(albumArtUrl = "updated"),
            track.withCurrentArtwork(mapOf(42L to "updated"))
        )
        assertEquals(track.copy(albumArtUrl = null), track.withCurrentArtwork(mapOf(42L to null)))
    }

    @Test
    fun albumArtworkIsMatchedByBothTitleAndArtistWithoutChangingRanking() {
        val album = TopAlbum(
            album = "Shared Title",
            artist = "Artist",
            albumArtUrl = "original",
            playCount = 7,
            totalTimeMs = 1_000L,
            uniqueTracks = 2,
            rank = 3
        )

        assertSame(
            album,
            album.withCurrentArtwork(mapOf(AlbumArtworkKey(album.album, "Other") to "wrong"))
        )
        assertSame(album, album.withCurrentArtwork(mapOf(album.artworkKey to "original")))
        assertEquals(
            album.copy(albumArtUrl = "new"),
            album.withCurrentArtwork(mapOf(album.artworkKey to "new"))
        )
        assertEquals(
            album.copy(albumArtUrl = null),
            album.withCurrentArtwork(mapOf(album.artworkKey to null))
        )
    }
}
