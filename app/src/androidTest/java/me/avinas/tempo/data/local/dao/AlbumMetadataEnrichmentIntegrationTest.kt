package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlbumMetadataEnrichmentIntegrationTest {
    @Test
    fun automaticFillRespectsCurrentArtistAndExistingMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val oldArtist = db.artistDao().insert(Artist(name = "Original artist", imageUrl = null))
            val newArtist = db.artistDao().insert(Artist(name = "Merged artist", imageUrl = null))
            val dao = db.albumDao()
            val album = Album(
                title = "Record",
                artistId = oldArtist,
                releaseYear = 1999,
                releaseType = "EP",
                artworkUrl = "",
            )
            val albumId = dao.insert(album)
            dao.reassignArtist(oldArtist, newArtist)

            assertEquals(0, dao.fillMissingReleaseMetadata(albumId, album.title, oldArtist, 2004, "Album", null, "release"))
            assertEquals(1, dao.fillMissingReleaseMetadata(albumId, album.title, newArtist, 2004, "Album", null, "release"))
            assertEquals(
                album.copy(id = albumId, artistId = newArtist, musicbrainzId = "release"),
                dao.getAlbumById(albumId),
            )
            assertEquals(0, dao.fillMissingReleaseMetadata(albumId, album.title, newArtist, 2004, "Album", "", "release"))
            assertEquals(1, dao.fillMissingReleaseMetadata(albumId, album.title, newArtist, null, null, "https://example.com/cover", "release"))
            assertEquals("https://example.com/cover", dao.getAlbumById(albumId)?.artworkUrl)
        } finally {
            db.close()
        }
    }

    @Test
    fun releaseObserverReflectsAutomaticFillAndManualClear() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val observed = Channel<AlbumReleaseMetadata?>(Channel.UNLIMITED)
        val dao = db.albumDao()
        val artistId = db.artistDao().insert(Artist(name = "Fixture artist", imageUrl = null))
        val album = Album(title = "Record", artistId = artistId, releaseYear = null, artworkUrl = null)
        val albumId = dao.insert(album)
        val collector = launch {
            dao.observeReleaseMetadata(albumId).distinctUntilChanged().collect { observed.send(it) }
        }
        try {
            withTimeout(5_000L) {
                val empty = AlbumReleaseMetadata(album.title, artistId, releaseYear = null, releaseType = null)
                assertEquals(empty, observed.receive())
                assertEquals(
                    1,
                    dao.fillMissingReleaseMetadata(albumId, album.title, artistId, 2004, "Album", null, "release"),
                )
                assertEquals(empty.copy(releaseYear = 2004, releaseType = "Album"), observed.receive())
                dao.update(requireNotNull(dao.getAlbumById(albumId)).copy(releaseYear = null, releaseType = null))
                assertEquals(empty, observed.receive())
            }
        } finally {
            collector.cancelAndJoin()
            observed.close()
            db.close()
        }
    }
}
