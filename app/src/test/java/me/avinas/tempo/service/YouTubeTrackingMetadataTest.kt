package me.avinas.tempo.service

import me.avinas.tempo.service.YouTubeTrackingMetadata.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeTrackingMetadataTest {
    @Test
    fun `strips corroborated channel and trailing video wrappers`() {
        assertEquals(
            Candidate("Track", "Artist"),
            YouTubeTrackingMetadata.preview(
                YOUTUBE,
                "Artist – Track (Official Video) [HD]",
                "Artist - Topic"
            )
        )
        assertEquals(
            Candidate("Track", "Artist"),
            YouTubeTrackingMetadata.preview(
                YOUTUBE,
                "Artist - Track [Official Audio]",
                "ArtistVEVO"
            )
        )
        assertEquals(
            Candidate("曲", "アーティスト"),
            YouTubeTrackingMetadata.preview(YOUTUBE, "ｱｰﾃｨｽﾄ - 曲 (Lyrics)", "アーティスト")
        )
    }

    @Test
    fun `keeps version qualifiers and meaningful title text`() {
        val versions = listOf("Live at Wembley", "2024 Remaster", "Club Remix")
        for (version in versions) {
            assertEquals(
                Candidate("Track ($version)", "Artist"),
                YouTubeTrackingMetadata.preview(YOUTUBE, "Track ($version) [Audio]", "Artist")
            )
        }
        assertNull(
            YouTubeTrackingMetadata.preview(YOUTUBE, "Song - Another Part", "Unknown Artist")
        )
        assertNull(YouTubeTrackingMetadata.preview(YOUTUBE, "HD", "Artist"))
        assertNull(YouTubeTrackingMetadata.preview(YOUTUBE, "News [HD] Today", "Artist"))
        assertNull(YouTubeTrackingMetadata.preview(YOUTUBE, "(Official Video)", "Artist"))
        assertNull(YouTubeTrackingMetadata.preview("com.spotify.music", "Track [Audio]", "Artist"))
    }

    @Test
    fun reviewedTitlesMeetThePromotionThresholdWhenSupplied() {
        val path = System.getenv("TEMPO_REVIEWED_TITLES")
        org.junit.Assume.assumeTrue("No reviewed title corpus", !path.isNullOrBlank())
        val inputs = mutableSetOf<List<String>>()
        var correct = 0
        java.io.File(requireNotNull(path)).forEachLine { line ->
            val fields = line.split('\t')
            require(
                fields.size == 4 && fields.none {
                    it.isBlank()
                }
            ) { "Invalid four-column title row" }
            require(inputs.add(fields.take(2))) { "Duplicate title and artist pair" }
            val result = YouTubeTrackingMetadata.preview(YOUTUBE, fields[0], fields[1])
                ?: Candidate(fields[0], fields[1])
            if (result == Candidate(fields[2], fields[3])) correct++
        }
        val total = inputs.size
        org.junit.Assert.assertTrue("Need 1,000 reviewed inputs", total >= 1000)
        org.junit.Assert.assertTrue(
            "Correct rows $correct of $total",
            correct * 100L >= total * 99L
        )
    }

    private companion object {
        const val YOUTUBE = "com.google.android.apps.youtube.music"
    }
}
