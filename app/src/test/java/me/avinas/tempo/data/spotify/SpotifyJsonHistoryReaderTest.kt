package me.avinas.tempo.data.spotify

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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
    includePrivateSessions: Boolean = false
) {
    val root = "/import-lab/spotify"
    val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    val service = SpotifyJsonHistoryReader(moshi)
    val staged = Buffer()
    val testClass = SpotifyJsonHistoryReaderTest::class.java
    val summary = checkNotNull(testClass.getResourceAsStream("$root/$file")).use { input ->
        service.parse(input, file, staged, includePrivateSessions)
    }
    val adapter = moshi.adapter(ParsedEntry::class.java)
    val actual = buildString {
        appendLine("title\tartist\tendUtc\tlistenedMs\ttrackId\tskipped\tpodcast\tprivate")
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
                    entry.privateSession
                ).joinToString("\t")
            )
        }
        appendLine("rows\tpodcasts\tmalformed\tprivateSkipped")
        appendLine(
            listOf(
                summary.entryCount,
                summary.podcastCount,
                summary.malformedCount,
                summary.privateSessionCount
            ).joinToString("\t")
        )
    }
    val expected = checkNotNull(testClass.getResource("$root/$golden.tsv")).readText()
    assertEquals(expected, actual)
}
