package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackMetadataPatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackMetadataBackfillIntegrationTest {
    @Test
    fun backfillPreservesManualFieldsAndRollsBackConflictingIdentity() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.trackDao()
            val initial = Track(
                title = "Song",
                artist = "Artist",
                album = null,
                duration = null,
                albumArtUrl = null,
                spotifyId = "",
                musicbrainzId = " ",
                youtubeId = "\t"
            )
            val id = dao.insert(initial)
            val edited = initial.copy(
                id = id,
                title = "Renamed song",
                artist = "Edited artist",
                album = "Manual album",
                duration = 180_000L,
                albumArtUrl = "https://example.test/manual.jpg",
                contentType = "PODCAST"
            )
            dao.update(edited)
            val other = initial.copy(
                title = "Different recording",
                spotifyId = "owned-sp",
                musicbrainzId = null,
                youtubeId = "owned-yt"
            )
            assertTrue(dao.insert(other) > 0L)

            val patch = TrackMetadataPatch(
                spotifyId = "new-sp",
                musicbrainzId = "new-mb",
                youtubeId = "new-yt",
                album = "Imported album",
                duration = 200_000L
            )
            val expected = edited.copy(
                spotifyId = "new-sp",
                musicbrainzId = "new-mb",
                youtubeId = "new-yt"
            )
            assertEquals(expected, dao.backfillMissingMetadata(id, patch))
            assertEquals(expected, dao.getTrackById(id))
            assertEquals(expected, dao.backfillMissingMetadata(id, patch))

            // A competing change after identity lookup is not silently overwritten.
            assertTrue(
                runCatching {
                    dao.backfillMissingMetadata(
                        id,
                        TrackMetadataPatch(spotifyId = "conflicting-sp")
                    )
                }.isFailure
            )
            assertEquals(expected, dao.getTrackById(id))

            // The uniqueness constraint protects other rows even when the target has gaps.
            val blankId = dao.insert(initial.copy(title = "Another unknown recording"))
            val before = dao.getTrackById(blankId)
            for (conflict in listOf(
                TrackMetadataPatch(spotifyId = "owned-sp", musicbrainzId = "must-not-land"),
                TrackMetadataPatch(youtubeId = "owned-yt", duration = 123L)
            )) {
                assertTrue(runCatching { dao.backfillMissingMetadata(blankId, conflict) }.isFailure)
                assertEquals(before, dao.getTrackById(blankId))
            }
            assertEquals(expected, dao.getTrackById(id))
        } finally {
            db.close()
        }
    }
}
