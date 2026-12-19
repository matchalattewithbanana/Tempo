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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListeningObservationStorageTest {
    @Test fun storageKeepsAmbiguousOwnersAndCascadesOnlyDeletedEvents() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val track = db.trackDao().insert(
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
            val dao = db.listeningEventDao()
            val canonical = ListeningEvent(
                track_id = track,
                timestamp = 1_700_000_000_000,
                playDuration = 60_000,
                completionPercentage = 50,
                source = "com.spotify.music"
            )
            val ids = dao.insertAll(
                listOf(
                    canonical,
                    canonical.copy(
                        timestamp =
                        canonical.timestamp + 2_000
                    )
                )
            )
            val observation = ListeningEventReconciliation.observationKey(
                track,
                ListeningImportPolicy.Play(canonical.timestamp, null, 0, "fm.last.import", null)
            )
            val rows = ids.map { ListeningObservation.from(it, observation) }
            dao.insertObservations(rows + rows)
            assertEquals(
                ids.toSet(),
                dao.getObservationOwnerIds(listOf(rows.first().observationKey)).toSet()
            )
            assertEquals(rows.toSet(), dao.getObservationsForEvents(ids).toSet())
            assertEquals(observation, rows.first().toObservation())
            assertEquals(120_000L, dao.getEventsForTrack(track).sumOf { it.playDuration })
            assertEquals(1, dao.deleteByIds(listOf(ids.first())))
            assertEquals(listOf(rows.last()), dao.getObservationsForEvents(ids))
            assertEquals(1, dao.deleteByIds(listOf(ids.last())))
            assertTrue(dao.getObservationsForEvents(ids).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun maintenanceProtectsWholeEvidenceBearingFingerprintGroups() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val track = db.trackDao().insert(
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
            val dao = db.listeningEventDao()
            val event = ListeningEvent(
                track_id = track,
                timestamp = 1700000000000,
                playDuration = 60000,
                completionPercentage = 50,
                source = "test",
                contentFingerprint = "protected"
            )
            val protected = dao.insertAll(listOf(event, event))
            val claim = ListeningEventReconciliation.observationKey(
                track,
                ListeningImportPolicy.Play(event.timestamp, null, 0, "fm.last.import", null)
            )
            val observation = ListeningObservation.from(protected.last(), claim)
            dao.insertObservations(listOf(observation))
            val ordinary = dao.insertAll(
                List(3) {
                    event.copy(
                        timestamp = event.timestamp + 1000,
                        contentFingerprint = "ordinary"
                    )
                }
            )
            val legacy = dao.insert(event.copy(contentFingerprint = null))
            assertEquals(2, dao.countExactFingerprintDuplicates())
            assertEquals(2, dao.deleteExactFingerprintDuplicates())
            assertEquals(0, dao.countExactFingerprintDuplicates())
            assertEquals(
                (protected + ordinary.first() + legacy).toSet(),
                dao.getEventsForTrack(track).map { it.id }.toSet()
            )
            assertEquals(listOf(observation), dao.getObservationsForEvents(protected))
        } finally {
            db.close()
        }
    }

    @Test fun conflictingRawInsertCannotErasePersistedClaims() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val track = db.trackDao().insert(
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
            val dao = db.listeningEventDao()
            val event = ListeningEvent(
                track_id = track,
                timestamp = 1700000000000,
                playDuration = 60000,
                completionPercentage = 50,
                source = "test"
            )
            val id = dao.insert(event)
            val claim = ListeningEventReconciliation.observationKey(
                track,
                ListeningImportPolicy.Play(event.timestamp, null, 0, "fm.last.import", null)
            )
            val row = ListeningObservation.from(id, claim)
            dao.insertObservations(listOf(row))
            try {
                dao.insert(event.copy(id = id, playDuration = 100))
                fail("Expected a primary-key conflict")
            } catch (_: android.database.sqlite.SQLiteConstraintException) {
                // A failed insert must leave the original counted event and its evidence intact.
            }
            assertEquals(60000L, dao.getEventsForTrack(track).single().playDuration)
            assertEquals(listOf(row), dao.getObservationsForEvents(listOf(id)))
            assertEquals(1, db.trackDao().deleteTrackWithAllData(track))
            assertTrue(dao.getEventsForTrack(track).isEmpty())
            assertTrue(dao.getObservationsForEvents(listOf(id)).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun localObservationKeyDistinguishesNullAndEmptyAndNormalizesPromotion() {
        val a = ListeningEventReconciliation.observationKey(
            1,
            ListeningImportPolicy.Play(10, null, 0, "fm.last.import", null)
        )
        val promoted = ListeningEventReconciliation.observationKey(
            1,
            ListeningImportPolicy.Play(10, 20, 10, "fm.last.import.promoted", null)
        )
        assertEquals(ListeningObservation.key(a), ListeningObservation.key(promoted))
        assertNotEquals(
            ListeningObservation.key(a),
            ListeningObservation.key(a.copy(play = a.play.copy(sessionId = "")))
        )
        assertNotEquals(ListeningObservation.key(a), ListeningObservation.key(a.copy(trackId = 2)))
    }

    @Test fun trackMergeRekeysClaimsAndPreservesUncertainEvidenceBearingPlays() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            suspend fun track(title: String) = db.trackDao().insert(
                Track(
                    title = title,
                    artist = "Artist",
                    album = null,
                    duration = null,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val source = track("Original")
            val target = track("Corrected")
            val other = track("Other")
            val dao = db.listeningEventDao()
            val live = ListeningEvent(
                track_id = source,
                timestamp = 1_700_000_000_000,
                playDuration = 60_000,
                completionPercentage = 50,
                source = "com.spotify.music",
                endTimestamp = 1_700_000_060_000,
                sessionId = "source-session"
            )
            val sourceId = dao.insertAllBatchedWithDedup(listOf(live)).insertedIds.single()
            val scrobble = live.copy(
                source = "fm.last.import",
                playDuration = 0,
                completionPercentage = 0,
                endTimestamp = null,
                sessionId = null
            )
            assertEquals(1, dao.insertAllBatchedWithDedup(listOf(scrobble)).skipped)
            val unrelated = dao.insertAll(
                listOf(live.copy(track_id = other, sessionId = "other"))
            ).single()
            val externalClaim = ListeningEventReconciliation.observationKey(
                source,
                ListeningImportPolicy.Play(
                    scrobble.timestamp + 100_000,
                    null,
                    0,
                    scrobble.source,
                    null
                )
            )
            dao.insertObservations(listOf(ListeningObservation.from(unrelated, externalClaim)))
            val targetPlay = live.copy(track_id = target, sessionId = "target-session")
            val targetId = dao.insertAllBatchedWithDedup(listOf(targetPlay)).insertedIds.single()

            val result = dao.mergeTrackHistory(source, target)
            assertEquals(1, result.moved)
            assertEquals(0, result.deduplicated)
            db.trackDao().deleteById(source)
            assertEquals(
                setOf(sourceId, targetId),
                dao.getEventsForTrack(target).map {
                    it.id
                }.toSet()
            )
            val rows = dao.getObservationsForEvents(listOf(sourceId, unrelated))
            assertEquals(2, rows.size)
            assertTrue(rows.all { it.trackId == target })
            val replay = scrobble.copy(track_id = target)
            assertEquals(1, dao.insertAllBatchedWithDedup(listOf(replay)).skipped)
            assertEquals(120_000L, dao.getEventsForTrack(target).sumOf { it.playDuration })
        } finally {
            db.close()
        }
    }

    @Test fun trackMergeTransfersEvidenceOnlyToUnambiguousExactOwner() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            suspend fun track(title: String) = db.trackDao().insert(
                Track(
                    title = title,
                    artist = "Artist",
                    album = null,
                    duration = null,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val source = track("Original")
            val target = track("Corrected")
            val dao = db.listeningEventDao()
            val live = ListeningEvent(
                track_id = source,
                timestamp = 1_700_000_000_000,
                playDuration = 60_000,
                completionPercentage = 50,
                source = "com.spotify.music",
                sessionId = "shared-session"
            )
            val sourceId = dao.insertAllBatchedWithDedup(listOf(live)).insertedIds.single()
            val targetId = dao.insertAllBatchedWithDedup(
                listOf(live.copy(track_id = target))
            ).insertedIds.single()
            val evidence = ListeningEventReconciliation.observationKey(
                source,
                ListeningImportPolicy.Play(live.timestamp, null, 0, "fm.last.import", null)
            )
            dao.insertObservations(listOf(ListeningObservation.from(sourceId, evidence)))
            assertEquals(
                ListeningEventDao.TrackHistoryMoveResult(0, 1),
                dao.mergeTrackHistory(source, target)
            )
            db.trackDao().deleteById(source)
            assertEquals(listOf(targetId), dao.getEventsForTrack(target).map { it.id })
            val saved = dao.getObservationsForEvents(listOf(targetId)).single()
            assertEquals(evidence.copy(trackId = target), saved.toObservation())
            assertTrue(dao.getObservationsForEvents(listOf(sourceId)).isEmpty())
        } finally {
            db.close()
        }
    }
}
