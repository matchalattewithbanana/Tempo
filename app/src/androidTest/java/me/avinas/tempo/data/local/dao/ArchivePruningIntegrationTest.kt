package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchivePruningIntegrationTest {
    @Test fun requiresExactCompleteCoverageAndRejectsStaleSnapshots() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val tracks = db.trackDao()
            val events = db.listeningEventDao()
            val archive = db.scrobbleArchiveDao()
            val trackId = tracks.insert(
                Track(
                    title = "Song",
                    artist = "Artist",
                    album = null,
                    duration = null,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val times = listOf(1000L, 2000L, 3000L, 3000L)
            val id = archive.insert(
                ScrobbleArchive(
                    trackHash = "hash", trackTitle = "Song",
                    artistName = "Artist", artistNameNormalized = "artist",
                    timestampsBlob = ArchiveTimestampCodec.compress(times), playCount = times.size,
                    firstScrobble = times.first(), lastScrobble = times.last(), importId = 1L
                )
            )
            val original = checkNotNull(archive.getById(id))
            suspend fun add(time: Long, sourceName: String = "fm.last.import") {
                events.insert(
                    ListeningEvent(
                        track_id = trackId,
                        timestamp = time,
                        playDuration = 60000L,
                        completionPercentage = 80,
                        source = sourceName
                    )
                )
            }
            add(1000)
            add(2000)
            add(9000)
            add(3000, "com.spotify.music")
            assertFalse(db.pruneCoveredArchive(original))
            add(3000)
            assertFalse(db.pruneCoveredArchive(original))
            add(3000, "fm.last.import.promoted")
            archive.update(original.copy(albumName = "Changed"))
            assertFalse(db.pruneCoveredArchive(original))
            assertTrue(db.pruneCoveredArchive(checkNotNull(archive.getById(id))))
            assertNull(archive.getById(id))
            assertEquals(6, events.countByTrackId(trackId))
        } finally {
            db.close()
        }
    }
}
