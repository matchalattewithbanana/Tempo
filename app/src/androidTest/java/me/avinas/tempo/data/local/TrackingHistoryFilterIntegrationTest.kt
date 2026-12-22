package me.avinas.tempo.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackingHistoryFilterIntegrationTest {
    @Test
    fun filtersBeforePagingWithoutHidingLegacyAndImportedPlays() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val trackId = database.trackDao().insert(
                Track(
                    title = "Song",
                    artist = "Artist",
                    album = null,
                    duration = 120_000L,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val base = ListeningEvent(
                track_id = trackId,
                timestamp = 1L,
                playDuration = 60_000L,
                completionPercentage = 50,
                source = "com.spotify.music"
            )
            database.listeningEventDao().insertAll(
                listOf(
                    base,
                    base.copy(timestamp = 2L, trackingConfidence = "player_reported"),
                    base.copy(timestamp = 3L, trackingConfidence = "inferred"),
                    base.copy(timestamp = 4L, trackingConfidence = "estimated"),
                    base.copy(timestamp = 5L, source = "fm.last.import")
                )
            )
            val dao = database.statsDao()
            assertEquals(
                listOf("estimated", "inferred"),
                dao.getHistory(limit = 2, offset = 1).map { it.trackingConfidence }
            )
            assertEquals(
                listOf(5L, 2L),
                dao.getHistory(limit = 2, offset = 0, includeInferredTracking = false)
                    .map { it.timestamp }
            )
            assertEquals(
                listOf(1L),
                dao.getHistory(limit = 2, offset = 2, includeInferredTracking = false)
                    .map { it.timestamp }
            )
            assertEquals(
                listOf(2L, 1L),
                dao.getHistoryExcludingLastFm(
                    limit = 2,
                    offset = 0,
                    includeInferredTracking = false
                )
                    .map { it.timestamp }
            )
        } finally {
            database.close()
        }
    }
}
