package me.avinas.tempo.data.spotify

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import me.avinas.tempo.data.spotify.SpotifyJsonHistoryReader.ParsedEntry
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyJsonHistoryReaderTest {
    @Test
    fun legacyExportMatchesGolden() {
        assertSpotifyFixture("StreamingHistory0.json", "legacy")
    }

    @Test
    fun extendedExportOmitsPrivatePlaysFromStagingByDefault() {
        assertSpotifyFixture("Streaming_History_Audio_0.json", "extended-default")
    }

    @Test
    fun explicitOptInStagesPrivatePlays() {
        assertSpotifyFixture("Streaming_History_Audio_0.json", "extended-opt-in", true)
    }

    @Test
    fun spotifyArchiveKeepsHistoryAndSkipsUnrelatedAccountFiles() {
        val history = fixture("Streaming_History_Audio_0.json").use { it.readBytes() }
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("data/Userdata.json"))
            zip.write("""{"displayName":"Example"}""".encodeToByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("history/Streaming_History_Audio_0.json"))
            zip.write(history)
            zip.closeEntry()
        }
        assertSpotifyFixture(
            "Spotify-account.zip",
            "extended-default",
            input = bytes.toByteArray().inputStream()
        )
    }
}

class SpotifyJsonHistoryReaderLimitsTest {
    private val reader = SpotifyJsonHistoryReader(
        Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    )

    @Test
    fun legacyArrayRejectsOversizedTitleInLaterRecord() {
        val title = "x".repeat(1024 * 1024)
        val json = """[{"trackName":"Song","artistName":"Artist"},{"trackName":"$title","artistName":"Artist"}]"""
        assertSizeLimit("StreamingHistory0.json", json.byteInputStream())
    }

    @Test
    fun archiveRejectsOversizedUnknownValueInExtendedArray() {
        val value = "x".repeat(1024 * 1024)
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("history/Streaming_History_Audio_0.json"))
            zip.write("""[{"ignored":"$value"}]""".encodeToByteArray())
        }
        assertSizeLimit("history.zip", bytes.toByteArray().inputStream())
    }

    @Test
    fun formatDetectionRejectsOversizedWhitespaceAndSchemaLookahead() {
        val padding = " ".repeat(1024 * 1024)
        assertSizeLimit("export.json", "${padding}[]".byteInputStream())
        assertSizeLimit("endsong_0.json", "${padding}[]".byteInputStream())
        assertSizeLimit("export.json", """[{"ignored":"$padding","ts":null}]""".byteInputStream())
    }

    @Test
    fun genericExtendedArrayDetectsLateSchemaKeyAndStreamsPastOneMegabyte() {
        val ignored = "x".repeat(400_000)
        val row = """{"ignored":"$ignored","master_metadata_track_name":"Song","master_metadata_album_artist_name":"Artist","ts":"2025-01-01T00:00:00Z"}"""
        val result = reader.parse(" \n[$row,$row,$row]".byteInputStream(), "export.json", Buffer())

        assertEquals(3, result.entryCount)
    }

    private fun assertSizeLimit(name: String, input: InputStream) {
        input.use {
            val error = assertThrows(IOException::class.java) { reader.parse(it, name, Buffer()) }
            assertTrue(error.message.orEmpty().contains("exceeds the size limit"))
        }
    }
}

class SpotifyNdjsonHistoryReaderTest {
    @Test
    fun newlineDelimitedExportAppliesTheSamePrivacyPolicy() {
        assertSpotifyFixture("endsong_0.json", "extended-default")
        assertSpotifyFixture("endsong_0.json", "extended-opt-in", true)
    }
}

private fun assertSpotifyFixture(
    file: String,
    golden: String,
    includePrivateSessions: Boolean = false,
    input: InputStream = fixture(file)
) {
    val root = "/import-lab/spotify"
    val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    val service = SpotifyJsonHistoryReader(moshi)
    val staged = Buffer()
    val testClass = SpotifyJsonHistoryReaderTest::class.java
    val summary = input.use {
        service.parse(it, file, staged, includePrivateSessions)
    }
    val adapter = moshi.adapter(ParsedEntry::class.java)
    val actual = buildString {
        appendLine(
            "title\tartist\tendUtc\tlistenedMs\ttrackId\tskipped\tpodcast\tprivate\toffline\taudiobook"
        )
        while (!staged.exhausted()) {
            val entry = checkNotNull(adapter.fromJson(staged.readUtf8LineStrict()))
            appendLine(
                listOf(
                    entry.trackName,
                    entry.artistName,
                    entry.endTimeMillis,
                    entry.msPlayed,
                    entry.spotifyTrackId.orEmpty(),
                    entry.wasSkipped,
                    entry.isPodcast,
                    entry.privateSession,
                    entry.offline,
                    entry.isAudiobook
                ).joinToString("\t")
            )
        }
        appendLine("rows\tpodcasts\tmalformed\tprivateSkipped\taudiobooks")
        appendLine(
            listOf(
                summary.entryCount,
                summary.podcastCount,
                summary.malformedCount,
                summary.privateSessionCount,
                summary.audiobookCount
            ).joinToString("\t")
        )
    }
    val expected = checkNotNull(testClass.getResource("$root/$golden.tsv")).readText()
    assertEquals(expected, actual)
}

private fun fixture(file: String): InputStream = checkNotNull(
    SpotifyJsonHistoryReaderTest::class.java.getResourceAsStream("/import-lab/spotify/$file")
)
