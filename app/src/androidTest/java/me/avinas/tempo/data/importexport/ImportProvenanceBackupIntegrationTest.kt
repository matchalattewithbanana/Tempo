package me.avinas.tempo.data.importexport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.squareup.moshi.JsonReader
import java.io.File
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.ImportBatch
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.profile.ProfileIdentity
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportProvenanceBackupIntegrationTest {
    @Test
    fun snapshotRestoresBatchAndProvenanceAfterRemappingTrackIds() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val directory = java.nio.file.Files.createTempDirectory(
            context.cacheDir.toPath(),
            "import-backup"
        )
            .toFile()
        try {
            val sourceId = source.trackDao().insert(track("Song"))
            target.trackDao().insert(track("Unrelated"))
            val batch = ImportBatch(
                id = "apple-import",
                provider = "apple_music",
                parserVersion = 1,
                startedAt = 1_700_000_100_000L,
                status = "complete",
                firstPlayAt = 1_700_000_000_000L,
                lastPlayAt = 1_700_000_000_000L,
                rowsRead = 1,
                rowsInserted = 1
            )
            source.importBatchDao().insert(batch)
            val original = ListeningEvent(
                track_id = sourceId,
                timestamp = 1_700_000_000_000L,
                playDuration = 60_000L,
                completionPercentage = 40,
                source = "com.apple.android.music.import.csv",
                importBatchId = batch.id,
                timestampBasis = "start",
                durationBasis = "measured",
                skipBasis = "provided",
                importFlags = 0
            )
            source.listeningEventDao().insert(original)
            val codec = TempoExportJsonCodec(buildImportExportMoshi())
            val file = File(directory, "backup.json")
            BackupSnapshotWriter(source, codec).write(file, ProfileIdentity()) { it }

            repeat(2) { attempt ->
                val staging = RestoreStagingStore(File(directory, "restore-$attempt.db"))
                val artwork = RestoreArtworkStaging(directory, File(directory, "artwork-$attempt"))
                try {
                    val data = file.source().buffer().use { input ->
                        staging.writeBatch {
                            codec.read(
                                JsonReader.of(input),
                                TempoExportJsonCodec.StreamHandlers(
                                    onListeningEventWithEvidence = { event, evidence ->
                                        staging.stage(event, evidence)
                                    }
                                )
                            )
                        }
                    }
                    assertEquals(TempoExportData.IMPORT_PROVENANCE_VERSION, data.version)
                    BackupDatabaseRestorer(target) {}.restore(
                        data,
                        emptyMap(),
                        staging,
                        ImportConflictStrategy.SKIP,
                        artwork
                    )
                } finally {
                    staging.closeAndDelete()
                    artwork.close()
                }
            }

            val restoredId = checkNotNull(
                target.trackDao().findByTitleAndArtist("Song", "Artist")
            ).id
            assertNotEquals(sourceId, restoredId)
            assertEquals(batch, target.importBatchDao().get(batch.id))
            val restored = target.listeningEventDao().getEventsForTrack(restoredId).single()
            assertEquals(
                original.copy(id = restored.id, track_id = restoredId, contentFingerprint = null),
                restored.copy(contentFingerprint = null)
            )
        } finally {
            source.close()
            target.close()
            directory.deleteRecursively()
        }
        Unit
    }

    private fun track(title: String) = Track(
        title = title,
        artist = "Artist",
        album = null,
        duration = null,
        albumArtUrl = null,
        spotifyId = null,
        musicbrainzId = null
    )
}
