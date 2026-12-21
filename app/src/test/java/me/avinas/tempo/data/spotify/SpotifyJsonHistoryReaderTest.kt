package me.avinas.tempo.data.spotify

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import me.avinas.tempo.data.spotify.SpotifyJsonHistoryReader.ParsedEntry
import okio.Buffer
import org.junit.Assert.assertEquals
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
