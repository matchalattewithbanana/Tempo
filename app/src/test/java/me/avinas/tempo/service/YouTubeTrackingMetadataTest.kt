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

    private companion object {
        const val YOUTUBE = "com.google.android.apps.youtube.music"
    }
}
