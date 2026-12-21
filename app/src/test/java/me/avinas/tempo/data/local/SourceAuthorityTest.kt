package me.avinas.tempo.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceAuthorityTest {

    @Test
    fun deezerXlsxExportHasFirstPartyExportAuthority() {
        assertEquals(
            70,
            SourceAuthority.rank("com.deezer.music.import.xlsx")
        )
    }

    @Test
    fun liveDeezerPlaybackStillOutranksImportedHistory() {
        assertEquals(
            100,
            SourceAuthority.rank("deezer.android.app")
        )
    }

    @Test
    fun currentAndLegacyProducersHaveExplicitProfiles() {
        val cases = mapOf(
            "com.spotify.music" to SourceProfile.OBSERVED_ANDROID,
            "desktop:SpotifyWeb" to SourceProfile.OBSERVED_DESKTOP,
            "com.spotify.music.import" to SourceProfile.SPOTIFY_RECENT,
            "com.spotify.music.import.json" to SourceProfile.FIRST_PARTY_EXPORT,
            "spotify.import.json" to SourceProfile.FIRST_PARTY_EXPORT,
            "com.deezer.music.import.xlsx" to SourceProfile.FIRST_PARTY_EXPORT,
            SourceAuthority.APPLE_MUSIC_EXPORT to SourceProfile.FIRST_PARTY_EXPORT,
            ListeningImportPolicy.YOUTUBE_EXPORT to SourceProfile.YOUTUBE_EXPORT,
            "fm.last.import" to SourceProfile.SCROBBLE,
            "fm.last.import.promoted" to SourceProfile.SCROBBLE,
            "lastfm:import.json" to SourceProfile.LEGACY_JSON_EXPORT,
            "com.spotify.music.import.reconstructed" to SourceProfile.RECONSTRUCTED,
            "in.krosbits.musicolet.import.reconstructed" to SourceProfile.RECONSTRUCTED
        )
        cases.forEach { (source, expected) ->
            assertEquals(source, expected, SourceAuthority.profile(source))
        }
    }

    @Test
    fun blankAndUnfamiliarSourceLabelsHaveNoAuthority() {
        val sources =
            listOf("", "desktop:", "ledger", "com.example.customplayer", "previous-export")
        sources.forEach { source ->
            assertEquals(source, SourceProfile.UNATTRIBUTED, SourceAuthority.profile(source))
            assertEquals(source, 0, SourceAuthority.rank(source))
        }
    }
}
