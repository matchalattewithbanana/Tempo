package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlbumAliasIntegrationTest {
    @Test fun aliasesAreScopedAndFollowSuccessiveMerges() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).build()
        try {
            val artist = db.artistDao().insert(Artist(name = "Artist A", imageUrl = null))
            val other = db.artistDao().insert(Artist(name = "Artist B", imageUrl = null))
            val dao = db.albumDao()
            suspend fun album(title: String, owner: Long, release: String? = null): Album {
                val row = Album(title = title, artistId = owner, releaseYear = null,
                    artworkUrl = null, musicbrainzId = release)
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
            val track = me.avinas.tempo.data.local.entities.Track(title = "Song", artist = "Artist A",
                album = "Old", duration = null, albumArtUrl = null, spotifyId = null, musicbrainzId = null,
                primaryArtistId = artist)
            val tracks = db.trackDao()
            val id = tracks.insert(track)
            assertEquals("Final", tracks.getTrackById(id)?.album)
            val locked = tracks.insert(track.copy(title = "Locked", albumManuallySet = true))
            assertEquals("Old", tracks.getTrackById(locked)?.album)
            val otherTrack = tracks.insert(track.copy(title = "Other", artist = "Artist B", primaryArtistId = other))
            assertEquals("Old", tracks.getTrackById(otherTrack)?.album)
            dao.deleteById(final.id)
            assertTrue(dao.getAlbumAliases().isEmpty())
        } finally { db.close() }
    }

    @Test fun artistMergeRetainsScopedAliasesAndRejectsConflictingOwnership() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).build()
        try {
            val a = db.artistDao().insert(Artist(name = "Artist A", imageUrl = null))
            val b = db.artistDao().insert(Artist(name = "Artist B", imageUrl = null))
            val c = db.artistDao().insert(Artist(name = "Artist C", imageUrl = null))
            val dao = db.albumDao()
            val row = Album(title = "Canonical", artistId = a, releaseYear = null, artworkUrl = null)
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
        } finally { db.close() }
    }

    @Test fun conflictingCanonicalTitleIsNotRedirected() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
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
        } finally { db.close() }
    }
}
