package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import java.util.Random
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.ListeningEvent
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupJsonCodecPropertyTest {
    private val codec = TempoExportJsonCodec(buildImportExportMoshi())

    private fun read(
        json: String,
        events: MutableList<Pair<ListeningEvent, List<BackupListeningObservation>>>
    ): TempoExportData = codec.read(
        JsonReader.of(Buffer().writeUtf8(json)),
        TempoExportJsonCodec.StreamHandlers(
            onListeningEventWithEvidence = { event, evidence -> events.add(event to evidence) }
        )
    )

    @Test
    fun `seeded streamed backups retain events and evidence across pages`() = runBlocking {
        val random = Random(0x54454d504fL)
        repeat(40) { case ->
            val version = if (case % 2 == 0) 9 else TempoExportData.CURRENT_VERSION
            val events = List(random.nextInt(12)) { index ->
                val timestamp = 1_700_000_000_000L + random.nextInt(1_000_000)
                ListeningEvent(
                    id = index + 1L,
                    track_id = 1L + random.nextInt(4),
                    timestamp = timestamp,
                    playDuration = random.nextInt(300_000).toLong(),
                    completionPercentage = random.nextInt(101),
                    source = "source-${random.nextInt(4)}",
                    endTimestamp = timestamp + 300_000L,
                    tzOffsetMinutes = 0
                )
            }
            val evidence = events.associate { event ->
                event.id to if (version >= 12 && random.nextBoolean()) {
                    listOf(
                        BackupListeningObservation(
                            event.track_id,
                            "provider",
                            event.timestamp,
                            123L,
                            null,
                            null
                        )
                    )
                } else {
                    emptyList()
                }
            }
            val shell = TempoExportData(
                version = version,
                exportedAt = 1_700_000_000_000L + case,
                appVersion = "property-test",
                schemaVersion = 1,
                userName = "listener-$case"
            )
            val buffer = Buffer()
            var offset = 0
            JsonWriter.of(buffer).use { writer ->
                codec.write(
                    writer = writer,
                    shell = shell,
                    eventPages = {
                        if (offset == events.size) {
                            null
                        } else {
                            val end = minOf(events.size, offset + 1 + random.nextInt(4))
                            events.subList(offset, end).also { offset = end }
                        }
                    },
                    archivePages = { null },
                    observationPage = { ids -> ids.associateWith { evidence.getValue(it) } }
                )
            }
            val json = buffer.readUtf8()
            val withUnknown = json.replaceFirst(
                "{",
                "{\"unknownProperty\":{\"items\":[${random.nextInt()},null,{\"value\":true}]},"
            )
            val decodedEvents =
                mutableListOf<Pair<ListeningEvent, List<BackupListeningObservation>>>()
            val decoded = read(withUnknown, decodedEvents)
            assertEquals("version, case $case", version, decoded.version)
            assertEquals("identity, case $case", shell.userName, decoded.userName)
            assertEquals(
                "events, case $case",
                events.map {
                    it to evidence.getValue(it.id)
                },
                decodedEvents
            )
            assertTrue(decoded.listeningEvents.isEmpty())
        }
    }

    @Test
    fun `every proper prefix of a streamed document is rejected`() {
        val document =
            """{"version":14,"listeningEvents":[{"id":1,"track_id":2,"timestamp":1700000000000,"playDuration":1000,"completionPercentage":50,"source":"test","tzOffsetMinutes":0}],"hotlinkedUrls":["https://example.test/art.jpg"]}"""
        val completeEvents = mutableListOf<Pair<ListeningEvent, List<BackupListeningObservation>>>()
        val complete = read(document, completeEvents)
        assertEquals(14, complete.version)
        assertEquals(1, completeEvents.size)
        assertEquals(listOf("https://example.test/art.jpg"), complete.hotlinkedUrls)

        for (cut in 0 until document.length) {
            try {
                read(document.substring(0, cut), mutableListOf())
                fail("Truncation at character $cut returned a partial backup")
            } catch (expected: Exception) {
                // Stream callbacks may have run, but a partial document must not return successfully.
            }
        }
    }
}
