package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlbumAliasIntegrationTest {
    @Test fun aliasesAreScopedAndFollowSuccessiveMerges() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist A", imageUrl = null))
            val other = db.artistDao().insert(Artist(name = "Artist B", imageUrl = null))
            val dao = db.albumDao()
            suspend fun album(title: String, owner: Long, release: String? = null): Album {
                val row = Album(
                    title = title,
                    artistId = owner,
                    releaseYear = null,
                    artworkUrl = null,
                    musicbrainzId = release
                )
                return row.copy(id = dao.insert(row))
            }
            val old = album("Old", artist, "old-release")
            val next = album("Next", artist, "next-release")
            val final = album("Final", artist, "final-release")
            val unrelated = album("Old", other)
            dao.redirectAlbumAliases(old, next.id)
            dao.deleteById(old.id)
            assertEquals(next.id, dao.resolveAlbumIdentity(artist, "Old", "old-release")?.id)
            assertNull(dao.resolveAlbumIdentity(artist, "Old", "unrelated-release"))
            assertEquals(unrelated.id, dao.resolveAlbumIdentity(other, "Old", null)?.id)
            dao.redirectAlbumAliases(next, final.id)
            dao.deleteById(next.id)
            assertEquals(final.id, dao.resolveAlbumIdentity(artist, "Old", "old-release")?.id)
            assertEquals(final.id, dao.resolveAlbumIdentity(artist, "Next", "next-release")?.id)
            assertEquals(2, dao.getAlbumAliases().size)
            val track = me.avinas.tempo.data.local.entities.Track(
                title = "Song",
                artist = "Artist A",
                album = "Old",
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                primaryArtistId = artist
            )
            val tracks = db.trackDao()
            val id = tracks.insert(track)
            assertEquals("Final", tracks.getTrackById(id)?.album)
            val locked = tracks.insert(track.copy(title = "Locked", albumManuallySet = true))
            assertEquals("Old", tracks.getTrackById(locked)?.album)
            val otherTrack = tracks.insert(
                track.copy(title = "Other", artist = "Artist B", primaryArtistId = other)
            )
            assertEquals("Old", tracks.getTrackById(otherTrack)?.album)
            dao.deleteById(final.id)
            assertTrue(dao.getAlbumAliases().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun trackResolverReturnsPersistedAlbumCorrection() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val canonical = db.albumDao().insert(
                Album(
                    title = "Corrected",
                    artistId = artist,
                    releaseYear = null,
                    artworkUrl = null
                )
            )
            db.albumDao().insertAlbumAlias(
                me.avinas.tempo.data.local.entities.AlbumAlias(artist, "Historical", canonical)
            )
            val repository = me.avinas.tempo.data.repository.RoomTrackRepository(
                context,
                db.trackDao(),
                db.trackArtistDao(),
                db.manualContentMarkDao(),
                db.enrichedMetadataDao()
            )
            val resolver = me.avinas.tempo.data.repository.TrackResolver(
                repository,
                db.trackAliasDao()
            )
            val result = resolver.resolve(
                me.avinas.tempo.data.repository.TrackResolver.Query(
                    title = "New recording",
                    artist = "Artist",
                    album = "Historical"
                )
            )
            assertTrue(result.isNewTrack)
            assertEquals("Corrected", result.track.album)
            assertEquals(db.trackDao().getTrackById(result.trackId), result.track)
        } finally {
            db.close()
        }
    }

    @Test
    fun archiveOnlyAndDirectRecordingUpdatesResolveAliasesWithoutChangingHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val other = db.artistDao().insert(Artist(name = "Other", imageUrl = null))
            val albums = db.albumDao()
            val canonical = albums.insert(
                Album(
                    title = "Corrected",
                    artistId = artist,
                    releaseYear = null,
                    artworkUrl = null,
                    musicbrainzId = "canonical-release"
                )
            )
            albums.insertAlbumAlias(
                me.avinas.tempo.data.local.entities.AlbumAlias(
                    artist,
                    "Old",
                    canonical,
                    "old-release"
                )
            )
            val tracks = db.trackDao()
            val track = me.avinas.tempo.data.local.entities.Track(
                title = "Recording",
                artist = "Artist",
                album = null,
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                primaryArtistId = artist
            )
            val id = tracks.insert(track)
            tracks.saveMusicBrainzRecording(id, "recording", "Old", null, "old-release")
            assertEquals("Corrected", tracks.getTrackById(id)?.album)
            val distinct = tracks.insert(track.copy(title = "Different"))
            tracks.saveMusicBrainzRecording(
                distinct,
                "recording-2",
                "Old",
                null,
                "different-release"
            )
            assertEquals("Old", tracks.getTrackById(distinct)?.album)
            val locked = tracks.insert(track.copy(title = "Locked", albumManuallySet = true))
            tracks.saveMusicBrainzRecording(locked, "recording-3", "Old", null, "old-release")
            assertNull(tracks.getTrackById(locked)?.album)

            val timestamps = listOf(1700000000000L, 1700000001500L)
            fun archive(title: String, name: String) =
                me.avinas.tempo.data.local.entities.ScrobbleArchive(
                    trackHash = ScrobbleArchive.generateTrackHash(
                        name,
                        title
                    ),
                    trackTitle = title, artistName = name, artistNameNormalized = name.lowercase(),
                    albumName = "Old",
                    timestampsBlob = me.avinas.tempo.data.local.ArchiveTimestampCodec.compress(
                        timestamps
                    ),
                    playCount = 2,
                    firstScrobble = timestamps.first(),
                    lastScrobble = timestamps.last(),
                    importId = 1
                )
            val rows =
                listOf(
                    archive("Archived only", "Artist"),
                    archive("Other recording", "Other"),
                    archive("Locked", "Artist")
                )
            val archives = db.scrobbleArchiveDao()
            archives.insertAll(rows)
            tracks.mirrorManualAlbumsForArchives(rows)
            val corrected = requireNotNull(archives.getByTrackHash(rows[0].trackHash))
            assertEquals("Corrected", corrected.albumName)
            assertEquals(2, corrected.playCount)
            assertArrayEquals(rows[0].timestampsBlob, corrected.timestampsBlob)
            assertEquals(timestamps.first(), corrected.firstScrobble)
            assertEquals(timestamps.last(), corrected.lastScrobble)
            assertEquals("Old", archives.getByTrackHash(rows[1].trackHash)?.albumName)
            assertNull(archives.getByTrackHash(rows[2].trackHash)?.albumName)
            assertEquals(0, tracks.mirrorManualAlbumsForArchives(rows))
            assertNotEquals(artist, other)
        } finally {
            db.close()
        }
    }

    @Test
    fun artistMergeRetainsScopedAliasesAndRejectsConflictingOwnership() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val a = db.artistDao().insert(Artist(name = "Artist A", imageUrl = null))
            val b = db.artistDao().insert(Artist(name = "Artist B", imageUrl = null))
            val c = db.artistDao().insert(Artist(name = "Artist C", imageUrl = null))
            val dao = db.albumDao()
            val row =
                Album(title = "Canonical", artistId = a, releaseYear = null, artworkUrl = null)
            val id = dao.insert(row)
            dao.insertAlbumAlias(me.avinas.tempo.data.local.entities.AlbumAlias(a, "Old", id))
            assertEquals(1, dao.reassignArtist(a, b))
            assertNull(dao.findAlbumAlias(a, "Old"))
            assertEquals(id, dao.findAlbumAlias(b, "Old")?.targetAlbumId)
            val unrelated = dao.insert(row.copy(artistId = c, title = "Old"))
            assertTrue(runCatching { dao.reassignArtist(b, c) }.isFailure)
            assertEquals(b, dao.getAlbumById(id)?.artistId)
            assertEquals(id, dao.findAlbumAlias(b, "Old")?.targetAlbumId)
            assertEquals(unrelated, dao.resolveAlbumIdentity(c, "Old", null)?.id)
        } finally {
            db.close()
        }
    }

    @Test fun conflictingCanonicalTitleIsNotRedirected() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val dao = db.albumDao()
            val row = Album(title = "Old", artistId = artist, releaseYear = null, artworkUrl = null)
            val first = row.copy(id = dao.insert(row))
            val second = row.copy(id = dao.insert(row))
            val target = dao.insert(row.copy(title = "Target"))
            assertNotEquals(first.id, second.id)
            assertTrue(runCatching { dao.redirectAlbumAliases(first, target) }.isFailure)
            assertTrue(dao.getAlbumAliases().isEmpty())
            assertNull(dao.resolveAlbumIdentity(artist, "Old", null))
        } finally {
            db.close()
        }
    }
}
