package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Album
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
class ManualAlbumMembershipIntegrationTest {
    @Test fun duplicateAlbumIdentityCannotBeUsedForMembershipWrites() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val album = db.albumDao().insert(Album(title = "Original", artistId = artist, releaseYear = null, artworkUrl = null))
            val duplicate = db.albumDao().insert(Album(title = "original", artistId = artist, releaseYear = null, artworkUrl = null))
            val dao = db.trackDao()
            val id = dao.insert(Track(title = "Song", artist = "Artist", album = "Original",
                duration = null, albumArtUrl = null, spotifyId = null, musicbrainzId = null, primaryArtistId = artist))
            assertEquals(0, dao.assignTrackToAlbum(id, duplicate))
            assertEquals(0, dao.removeTrackFromAlbum(id, album))
            assertEquals("Original", dao.getTrackById(id)?.album)
            assertFalse(checkNotNull(dao.getTrackById(id)).albumManuallySet)
        } finally { db.close() }
    }

    @Test fun removalAssignmentAndResetSurviveAutomaticWrites() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).build()
        try {
            val dao = db.trackDao()
            val artistId = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val albumId = db.albumDao().insert(Album(title = "Original", artistId = artistId,
                releaseYear = null, artworkUrl = null))
            val id = dao.insert(Track(title = "Song", artist = "Artist", album = "Original",
                duration = null, albumArtUrl = null, spotifyId = null,
                musicbrainzId = null, primaryArtistId = artistId))
            val stale = checkNotNull(dao.getTrackById(id))
            assertEquals(1, dao.removeTrackFromAlbum(id, albumId))
            assertTrue(checkNotNull(dao.getTrackById(id)).albumManuallySet)
            dao.backfillMissingMetadata(id, TrackMetadataPatch(album = "Imported", duration = 60_000L))
            dao.saveMusicBrainzRecording(id, "recording", "Remote album", null)
            dao.update(stale.copy(title = "Edited"))
            val removed = checkNotNull(dao.getTrackById(id))
            assertNull(removed.album)
            assertTrue(removed.albumManuallySet)
            assertEquals("Edited", removed.title)
            assertEquals(1, dao.assignTrackToAlbum(id, albumId))
            dao.update(removed.copy(album = "Wrong"))
            assertEquals("Original", dao.getTrackById(id)?.album)
            assertEquals(1, dao.reassignAlbumTracks("Original", "Renamed", artistId, "Artist"))
            assertEquals("Renamed", dao.getTrackById(id)?.album)
            assertTrue(checkNotNull(dao.getTrackById(id)).albumManuallySet)
            assertEquals(1, dao.resetManualAlbumMembership(id))
            assertFalse(checkNotNull(dao.getTrackById(id)).albumManuallySet)
            assertEquals("Renamed", dao.getTrackById(id)?.album)
            dao.update(checkNotNull(dao.getTrackById(id)).copy(album = null))
            assertEquals("Automatic", dao.backfillMissingMetadata(id,
                TrackMetadataPatch(album = "Automatic")).album)
            assertEquals(0, dao.resetManualAlbumMembership(id))
        } finally {
            db.close()
        }
    }
}
