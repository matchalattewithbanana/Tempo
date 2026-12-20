package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackAlias
import me.avinas.tempo.data.local.entities.TrackMetadataPatch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualAlbumMembershipIntegrationTest {
    @Test fun mirrorsUnambiguousArchiveWithoutChangingListeningData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val album = db.albumDao().insert(
                Album(title = "New", artistId = artist, releaseYear = null, artworkUrl = null)
            )
            val dao = db.trackDao()
            val track = Track(
                title = "Song",
                artist = "Artist",
                album = "Old",
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                primaryArtistId = artist
            )
            val id = dao.insert(track)
            val blob = ArchiveTimestampCodec.compress(listOf(1000L, 2000L))
            val archiveDao = db.scrobbleArchiveDao()
            val archiveId = archiveDao.insert(
                ScrobbleArchive(
                    trackHash = ScrobbleArchive.generateTrackHash(
                        "Artist",
                        "Song"
                    ),
                    trackTitle = "Song",
                    artistName = "Artist", artistNameNormalized = "artist", albumName = "Old",
                    timestampsBlob =
                    blob,
                    playCount = 2, firstScrobble = 1000L, lastScrobble = 2000L, importId = 1L
                )
            )
            assertEquals(1, dao.changeAlbumMembership(id, album, remove = false))
            assertEquals("New", archiveDao.getById(archiveId)?.albumName)
            assertEquals(1, dao.changeAlbumMembership(id, album, remove = true))
            val removed = checkNotNull(archiveDao.getById(archiveId))
            assertNull(removed.albumName)
            assertArrayEquals(blob, removed.timestampsBlob)
            assertEquals(2, removed.playCount)
            assertEquals(1000L, removed.firstScrobble)
            assertEquals(2000L, removed.lastScrobble)
            // Another owner of the identity makes archive mirroring unsafe.
            val other = dao.insert(track.copy(title = "Different"))
            db.trackAliasDao().insertAlias(
                TrackAlias(
                    targetTrackId = other,
                    originalTitle = "song",
                    originalArtist = "artist"
                )
            )
            assertEquals(1, dao.changeAlbumMembership(id, album, remove = false))
            assertNull(archiveDao.getById(archiveId)?.albumName)
            assertEquals("New", dao.getTrackById(id)?.album)
        } finally {
            db.close()
        }
    }

    @Test fun futureArchivePagesRespectManualAssignmentsAndExplicitRemoval() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val tracks = db.trackDao()
            val archives = db.scrobbleArchiveDao()
            fun track(title: String, album: String?, manual: Boolean) = Track(
                title = title,
                artist = "Artist",
                album = album,
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                albumManuallySet = manual
            )
            tracks.insert(track("Assigned", "Local", true))
            tracks.insert(track("Removed", null, true))
            tracks.insert(track("Automatic", "Other", false))
            tracks.insert(track("Ambiguous", "Local", true))
            tracks.insert(track("ambiguous", "Other", false))
            val blob = ArchiveTimestampCodec.compress(listOf(1000L, 1500L))
            fun row(title: String) = ScrobbleArchive(
                trackHash = ScrobbleArchive.generateTrackHash("artist", title), trackTitle = title,
                artistName = "artist", artistNameNormalized = "artist", albumName = "Remote",
                timestampsBlob = blob, playCount = 2, firstScrobble = 1000L,
                lastScrobble = 1500L, importId = 1L
            )
            val incoming =
                listOf(row("assigned"), row("Removed"), row("Automatic"), row("Ambiguous"))
            archives.insertAll(incoming)
            assertEquals(2, tracks.mirrorManualAlbumsForArchives(incoming))
            assertEquals(0, tracks.mirrorManualAlbumsForArchives(incoming))
            val saved = incoming.map { checkNotNull(archives.getByTrackHash(it.trackHash)) }
            assertEquals(listOf("Local", null, "Remote", "Remote"), saved.map { it.albumName })
            saved.forEach {
                assertArrayEquals(blob, it.timestampsBlob)
                assertEquals(2, it.playCount)
                assertEquals(1500L, it.lastScrobble)
            }
        } finally {
            db.close()
        }
    }

    @Test fun duplicateAlbumIdentityCannotBeUsedForMembershipWrites() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val album = db.albumDao().insert(
                Album(title = "Original", artistId = artist, releaseYear = null, artworkUrl = null)
            )
            val duplicate = db.albumDao().insert(
                Album(title = "original", artistId = artist, releaseYear = null, artworkUrl = null)
            )
            val dao = db.trackDao()
            val id = dao.insert(
                Track(
                    title = "Song",
                    artist = "Artist",
                    album = "Original",
                    duration = null,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null,
                    primaryArtistId = artist
                )
            )
            assertEquals(0, dao.assignTrackToAlbum(id, duplicate))
            assertEquals(0, dao.removeTrackFromAlbum(id, album))
            assertEquals("Original", dao.getTrackById(id)?.album)
            assertFalse(checkNotNull(dao.getTrackById(id)).albumManuallySet)
        } finally {
            db.close()
        }
    }

    @Test fun removalAssignmentAndResetSurviveAutomaticWrites() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.trackDao()
            val artistId = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val albumId = db.albumDao().insert(
                Album(
                    title = "Original",
                    artistId = artistId,
                    releaseYear = null,
                    artworkUrl = null
                )
            )
            val id = dao.insert(
                Track(
                    title = "Song",
                    artist = "Artist",
                    album = "Original",
                    duration = null,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null,
                    primaryArtistId = artistId
                )
            )
            val stale = checkNotNull(dao.getTrackById(id))
            assertEquals(1, dao.removeTrackFromAlbum(id, albumId))
            assertTrue(checkNotNull(dao.getTrackById(id)).albumManuallySet)
            dao.backfillMissingMetadata(
                id,
                TrackMetadataPatch(album = "Imported", duration = 60_000L)
            )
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
            assertEquals(
                "Automatic",
                dao.backfillMissingMetadata(
                    id,
                    TrackMetadataPatch(album = "Automatic")
                ).album
            )
            assertEquals(0, dao.resetManualAlbumMembership(id))
        } finally {
            db.close()
        }
    }
}
