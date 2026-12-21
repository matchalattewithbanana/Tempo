package me.avinas.tempo.data.lastfm

import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastFmDurationPolicyTest {
    private val track = Track(
        title = "Song",
        artist = "Artist",
        album = null,
        duration = null,
        albumArtUrl = null,
        spotifyId = null,
        musicbrainzId = null
    )

    @Test
    fun localTrackLengthAvoidsAnotherLookup() = runBlocking {
        val duration = lastFmTrackLength(track.copy(duration = 91_000L), providerLength = 94_000L) {
            error("A stored length is already available")
        }
        assertEquals(91_000L, duration)
    }

    @Test
    fun cachedEnrichmentIsUsedBeforeLeavingTheLengthUnknown() = runBlocking {
        assertEquals(93_000L, lastFmTrackLength(track, providerLength = 0L) { 93_000L })
        assertNull(lastFmTrackLength(track) { null })
        assertNull(lastFmTrackLength(track) { 0L })
    }

    @Test
    fun explicitManualClearIsRespected() = runBlocking {
        val duration = lastFmTrackLength(track.copy(durationManuallySet = true), 92_000L) {
            error("A manual clear should suppress automatic length")
        }
        assertNull(duration)
    }
}
