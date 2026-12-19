package me.avinas.tempo.data.importexport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.squareup.moshi.JsonReader
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ListeningEventReconciliation
import me.avinas.tempo.data.local.ListeningImportPolicy
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ListeningObservation
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.profile.ProfileIdentity
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ObservationBackupRestoreIntegrationTest {
    @Test fun snapshotRestoreRemapsCrossTrackClaimsAndPreservesIndependentOwners() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val root = File(context.cacheDir, "evidence-backup-${UUID.randomUUID()}").apply { mkdirs() }
        fun track(title: String) = Track(
            title = title,
            artist = "Artist",
            album = null,
            duration = 180000,
            albumArtUrl = null,
            spotifyId = null,
            musicbrainzId = null
        )
        try {
            val canonicalTrack = source.trackDao().insert(track("Canonical"))
            val observationTrack = source.trackDao().insert(track("Alias"))
            target.trackDao().insert(track("Unrelated"))
            target.trackDao().insert(track("Another unrelated"))
            val dao = source.listeningEventDao()
            val event = ListeningEvent(
                track_id = canonicalTrack,
                timestamp = 1700000000000,
                playDuration = 120000,
                completionPercentage = 66,
                source = "canonical"
            )
            val first = dao.insert(event)
            val second = dao.insert(event)
            // An independent canonical row with no recorded claims must also survive.
            dao.insert(event)
            val observations = listOf("session-a", "session-b").map { session ->
                ListeningEventReconciliation.observationKey(
                    observationTrack,
                    ListeningImportPolicy.Play(
                        event.timestamp - 1000,
                        null,
                        120000,
                        "provider",
                        session
                    )
                )
            }
            dao.insertObservations(
                listOf(
                    ListeningObservation.from(first, observations[0]),
                    ListeningObservation.from(second, observations[1])
                )
            )
            val codec = TempoExportJsonCodec(buildImportExportMoshi())
            val file = File(root, "snapshot.json")
            BackupSnapshotWriter(source, codec).write(file, ProfileIdentity()) { it }

            suspend fun restore(strategy: ImportConflictStrategy) {
                val staging = RestoreStagingStore(File(root, "rows-${UUID.randomUUID()}.db"))
                val artwork = RestoreArtworkStaging(root, File(root, "artwork"))
                try {
                    val data = file.source().buffer().use { input ->
                        staging.writeBatch {
                            codec.read(
                                JsonReader.of(input),
                                TempoExportJsonCodec.StreamHandlers(onListeningEventWithEvidence = {
                                        row,
                                        evidence
                                    ->
                                    staging.stage(row, evidence)
                                })
                            )
                        }
                    }
                    assertEquals(TempoExportData.CURRENT_VERSION, data.version)
                    BackupDatabaseRestorer(target) {
                    }.restore(data, emptyMap(), staging, strategy, artwork)
                } finally {
                    staging.closeAndDelete()
                    artwork.close()
                }
            }

            restore(ImportConflictStrategy.SKIP)
            val localTracks = target.trackDao().getAllSync().associateBy { it.title }
            val localCanonical = localTracks.getValue("Canonical").id
            val localAlias = localTracks.getValue("Alias").id
            assertNotEquals(observationTrack, localAlias)
            suspend fun assertPreserved() {
                val rows = target.listeningEventDao().getEventsForTrack(localCanonical)
                assertEquals(3, rows.size)
                val evidence = target.listeningEventDao().getObservationsForEvents(
                    rows.map {
                        it.id
                    }
                )
                assertEquals(2, evidence.size)
                assertEquals(2, evidence.map { it.eventId }.distinct().size)
                assertEquals(setOf("session-a", "session-b"), evidence.map { it.sessionId }.toSet())
                assertTrue(evidence.all { it.trackId == localAlias })
                assertEquals(
                    observations.map {
                        ListeningObservation.key(it.copy(trackId = localAlias))
                    }.toSet(),
                    evidence.map { it.observationKey }.toSet()
                )
            }
            assertPreserved()
            restore(ImportConflictStrategy.SKIP)
            assertPreserved()
            restore(ImportConflictStrategy.REPLACE)
            assertPreserved()
        } finally {
            source.close()
            target.close()
            root.deleteRecursively()
        }
    }
}
