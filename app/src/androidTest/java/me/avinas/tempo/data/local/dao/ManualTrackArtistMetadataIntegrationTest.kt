package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackMetadataPatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualTrackArtistMetadataIntegrationTest {
    @Test fun automaticWritersPreserveExplicitEmptyFieldsIndependently() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artists = db.artistDao()
            val id = artists.insert(Artist(name = "Artist", imageUrl = null, country = "IN"))
            val original = requireNotNull(artists.getArtistById(id))
            artists.updateWithExplicitMetadata(
                original.copy(
                    genres = emptyList(),
                    genresManuallySet = true,
                    country = null,
                    countryManuallySet = true
                )
            )
            artists.update(
                original.copy(genres = listOf("Pop"), country = "US", artistType = "Group")
            )
            artists.updateCountry(id, "GB")
            artists.updateGenres(id, listOf("Rock"))
            val saved = requireNotNull(artists.getArtistById(id))
            assertTrue(saved.genresManuallySet)
            assertTrue(saved.genres.isEmpty())
            assertTrue(saved.countryManuallySet)
            assertNull(saved.country)
            assertEquals("Group", saved.artistType)
            assertFalse(saved.artistTypeManuallySet)

            val tracks = db.trackDao()
            val trackId = tracks.insert(
                Track(
                    title = "Song",
                    artist = "Artist",
                    album = null,
                    duration = 120000,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val track = requireNotNull(tracks.getTrackById(trackId))
            assertEquals(1, tracks.setDurationOverride(trackId, null, true))
            tracks.update(track.copy(duration = 300000))
            val patched = tracks.backfillMissingMetadata(
                trackId,
                TrackMetadataPatch(duration = 240000, album = "Record")
            )
            assertNull(patched.duration)
            assertTrue(patched.durationManuallySet)
            assertEquals("Record", patched.album)
            assertEquals(1, tracks.setDurationOverride(trackId, null, false))
            assertEquals(
                240000L,
                tracks.backfillMissingMetadata(
                    trackId,
                    TrackMetadataPatch(duration = 240000)
                ).duration
            )
        } finally {
            db.close()
        }
    }
}
