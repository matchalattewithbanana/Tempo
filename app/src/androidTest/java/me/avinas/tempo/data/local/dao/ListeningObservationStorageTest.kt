package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ListeningEventReconciliation
import me.avinas.tempo.data.local.ListeningImportPolicy
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ListeningObservation
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListeningObservationStorageTest {
    @Test fun storageKeepsAmbiguousOwnersAndCascadesOnlyDeletedEvents() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).build()
        try {
            val track = db.trackDao().insert(Track(title = "Song", artist = "Artist", album = null,
                duration = null, albumArtUrl = null, spotifyId = null, musicbrainzId = null))
            val dao = db.listeningEventDao()
            val canonical = ListeningEvent(track_id = track, timestamp = 1_700_000_000_000,
                playDuration = 60_000, completionPercentage = 50, source = "com.spotify.music")
            val ids = dao.insertAll(listOf(canonical, canonical.copy(timestamp = canonical.timestamp + 2_000)))
            val observation = ListeningEventReconciliation.observationKey(track,
                ListeningImportPolicy.Play(canonical.timestamp, null, 0, "fm.last.import", null))
            val rows = ids.map { ListeningObservation.from(it, observation) }
            dao.insertObservations(rows + rows)
            assertEquals(ids.toSet(), dao.getObservationOwnerIds(listOf(rows.first().observationKey)).toSet())
            assertEquals(rows.toSet(), dao.getObservationsForEvents(ids).toSet())
            assertEquals(observation, rows.first().toObservation())
            assertEquals(120_000L, dao.getEventsForTrack(track).sumOf { it.playDuration })
            assertEquals(1, dao.deleteByIds(listOf(ids.first())))
            assertEquals(listOf(rows.last()), dao.getObservationsForEvents(ids))
            assertEquals(1, dao.deleteByIds(listOf(ids.last())))
            assertTrue(dao.getObservationsForEvents(ids).isEmpty())
        } finally { db.close() }
    }

    @Test fun localObservationKeyDistinguishesNullAndEmptyAndNormalizesPromotion() {
        val a = ListeningEventReconciliation.observationKey(1,
            ListeningImportPolicy.Play(10, null, 0, "fm.last.import", null))
        val promoted = ListeningEventReconciliation.observationKey(1,
            ListeningImportPolicy.Play(10, 20, 10, "fm.last.import.promoted", null))
        assertEquals(ListeningObservation.key(a), ListeningObservation.key(promoted))
        assertNotEquals(ListeningObservation.key(a), ListeningObservation.key(a.copy(
            play = a.play.copy(sessionId = ""))))
        assertNotEquals(ListeningObservation.key(a), ListeningObservation.key(a.copy(trackId = 2)))
    }
}
