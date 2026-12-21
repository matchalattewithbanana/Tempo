package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.ImportBatch
import me.avinas.tempo.data.local.entities.ListeningEvent
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportProvenanceCodecTest {
    private val codec = TempoExportJsonCodec(buildImportExportMoshi())
    private val batch =
        ImportBatch("batch-id", "apple_music", 1, 1_700_000_000_000L, "complete", null, null)
    private val event = ListeningEvent(
        track_id = 5L,
        timestamp = 1_700_000_000_000L,
        playDuration = 62_000L,
        completionPercentage = 56,
        source = "com.apple.android.music.import.csv",
        importBatchId = batch.id,
        timestampBasis = "start",
        durationBasis = "measured",
        skipBasis = "provided",
        importFlags = 0
    )

    @Test
    fun provenanceAndManifestSurviveStreamingRoundTrip() = runBlocking {
        val sink = Buffer()
        write(sink, TempoExportData.IMPORT_PROVENANCE_VERSION, listOf(batch))
        val plays = mutableListOf<ListeningEvent>()
        val restored = codec.read(
            JsonReader.of(sink),
            TempoExportJsonCodec.StreamHandlers(onListeningEvent = { plays.add(it) })
        )
        assertEquals(listOf(batch), restored.importBatches)
        assertEquals(listOf(event), plays)
    }

    @Test
    fun streamStillReadsBackupsWithoutProvenance() = runBlocking {
        val legacyEvent = event.copy(
            importBatchId = null,
            timestampBasis = null,
            durationBasis = null,
            skipBasis = null,
            importFlags = null
        )
        val sink = Buffer()
        write(sink, TempoExportData.CURRENT_VERSION, emptyList(), legacyEvent)
        val parsed = mutableListOf<ListeningEvent>()
        val restored = codec.read(
            JsonReader.of(sink),
            TempoExportJsonCodec.StreamHandlers(onListeningEvent = { parsed.add(it) })
        )
        assertEquals(14, restored.version)
        assertEquals(emptyList<ImportBatch>(), restored.importBatches)
        assertEquals(listOf(legacyEvent), parsed)
    }

    @Test
    fun oldWireFormatCannotWriteNewProvenance() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking { write(Buffer(), TempoExportData.CURRENT_VERSION, listOf(batch)) }
        }
    }

    @Test
    fun anOrphanedEventDoesNotProduceAnApparentlyCompleteBackup() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking { write(Buffer(), TempoExportData.IMPORT_PROVENANCE_VERSION, emptyList()) }
        }
    }

    private suspend fun write(
        sink: Buffer,
        version: Int,
        batches: List<ImportBatch>,
        playback: ListeningEvent = event
    ) {
        var page: List<ListeningEvent>? = listOf(playback)
        codec.write(
            writer = JsonWriter.of(sink),
            shell = TempoExportData(
                version = version,
                appVersion = "test",
                schemaVersion = 64,
                importBatches = batches
            ),
            eventPages = { page.also { page = null } },
            archivePages = { null }
        )
    }
}
