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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchivePromotionIntegrationTest {
    private fun database() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        AppDatabase::class.java
    ).build()

    private suspend fun AppDatabase.archive(times: List<Long>): ScrobbleArchive {
        val row = ScrobbleArchive(
            trackHash = "archive", trackTitle = "Song", artistName = "Artist",
            artistNameNormalized = "artist", timestampsBlob = ArchiveTimestampCodec.compress(times),
            playCount = times.size,
            firstScrobble = times.first(),
            lastScrobble = times.last(),
            importId = 1L
        )
        val id = scrobbleArchiveDao().insert(row)
        return checkNotNull(scrobbleArchiveDao().getById(id))
    }

    private suspend fun AppDatabase.promote(row: ScrobbleArchive) =
        promoteVerifiedArchive(row, 80, 300000L)

    @Test fun exactExistingCoverageAndMissingPlayAreTransferredOnce() = runBlocking {
        val db = database()
        try {
            val row = db.archive(listOf(1000L, 400000L))
            val id = db.trackDao().insert(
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
            db.listeningEventDao().insert(
                ListeningEvent(
                    track_id = id,
                    timestamp = 1000L,
                    playDuration = 210000L,
                    completionPercentage = 80,
                    source = "fm.last.import"
                )
            )
            val result = db.promote(row)
            assertEquals(id, result.track.id)
            assertEquals(1, result.eventsCreated)
            assertEquals(1, result.alreadyCovered)
            assertNull(db.scrobbleArchiveDao().getById(row.id))
            assertEquals(2, db.listeningEventDao().countByTrackId(id))
            val promoted = db.listeningEventDao().getEventsForTrack(id)
                .single { it.source == "fm.last.import.promoted" }
            assertEquals(0L, promoted.playDuration)
            assertNull(promoted.endTimestamp)
            assertNull(promoted.estimatedDurationMs)
        } finally {
            db.close()
        }
    }

    @Test fun insufficientMultiplicityRollsBackNewTrackAndEvents() = runBlocking {
        val db = database()
        try {
            val row = db.archive(listOf(1000L, 1000L, 400000L))
            assertTrue(runCatching { db.promote(row) }.isFailure)
            assertEquals(row, db.scrobbleArchiveDao().getById(row.id))
            assertTrue(db.trackDao().findExactIdentityCandidates("Song", "Artist").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun crossProviderOverlapRollsBackWithoutDeletingArchive() = runBlocking {
        val db = database()
        try {
            val row = db.archive(listOf(1000L, 400000L))
            val id = db.trackDao().insert(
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
            val event = ListeningEvent(
                track_id = id,
                timestamp = 1000L,
                playDuration = 210000L,
                completionPercentage = 80,
                source = "com.spotify.music"
            )
            val eventId = db.listeningEventDao().insert(event)
            assertTrue(runCatching { db.promote(row) }.isFailure)
            assertEquals(row, db.scrobbleArchiveDao().getById(row.id))
            assertEquals(
                listOf(event.copy(id = eventId)),
                db.listeningEventDao().getEventsForTrack(id)
            )
        } finally {
            db.close()
        }
    }

    @Test fun conflictingTracksCannotReceiveArchivedPlays() = runBlocking {
        val db = database()
        try {
            val row = db.archive(listOf(1000L))
            val track = Track(
                title = "Song",
                artist = "Artist",
                album = null,
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null
            )
            db.trackDao().insert(track)
            db.trackDao().insert(track.copy(title = "song"))
            assertTrue(runCatching { db.promote(row) }.isFailure)
            assertEquals(row, db.scrobbleArchiveDao().getById(row.id))
        } finally {
            db.close()
        }
    }
}
