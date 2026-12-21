package me.avinas.tempo.data.local

import me.avinas.tempo.data.DefaultMusicApps

/** The timing evidence a known source is expected to carry during reconciliation. */
internal enum class SourceProfile(val authority: Int, val isImport: Boolean) {
    OBSERVED_ANDROID(100, false),
    OBSERVED_DESKTOP(90, false),
    FIRST_PARTY_EXPORT(70, true),
    YOUTUBE_EXPORT(65, true),
    LEGACY_JSON_EXPORT(60, true),
    SPOTIFY_RECENT(55, true),
    SCROBBLE(50, true),
    LEGACY_IMPORT(50, true),
    RECONSTRUCTED(40, true),
    UNATTRIBUTED(0, false)
}

/**
 * Resolves persisted source IDs to reconciliation policy. Unknown IDs remain readable
 * and can deduplicate within their own source, with no cross-source claims.
 */
object SourceAuthority {
    const val APPLE_MUSIC_EXPORT = "com.apple.android.music.import.csv"

    private val trackedApps = DefaultMusicApps.MUSIC_APPS.mapTo(hashSetOf()) { it.packageName }
    private val imports = mapOf(
        "com.spotify.music.import.json" to SourceProfile.FIRST_PARTY_EXPORT,
        "spotify.import.json" to SourceProfile.FIRST_PARTY_EXPORT,
        "com.deezer.music.import.xlsx" to SourceProfile.FIRST_PARTY_EXPORT,
        APPLE_MUSIC_EXPORT to SourceProfile.FIRST_PARTY_EXPORT,
        "com.google.android.apps.youtube.music.import.json" to SourceProfile.YOUTUBE_EXPORT,
        "lastfm:import.json" to SourceProfile.LEGACY_JSON_EXPORT,
        "com.spotify.music.import" to SourceProfile.SPOTIFY_RECENT,
        "fm.last.import" to SourceProfile.SCROBBLE,
        "fm.last.import.promoted" to SourceProfile.SCROBBLE,
        "com.spotify.music.import.reconstructed" to SourceProfile.RECONSTRUCTED,
        "in.krosbits.musicolet.import.reconstructed" to SourceProfile.RECONSTRUCTED,
        "import" to SourceProfile.LEGACY_IMPORT
    )

    internal fun profile(source: String): SourceProfile = imports[source] ?: when {
        source in trackedApps -> SourceProfile.OBSERVED_ANDROID
        source.startsWith("desktop:") && source.substringAfter(':').isNotBlank() ->
            SourceProfile.OBSERVED_DESKTOP
        else -> SourceProfile.UNATTRIBUTED
    }

    fun rank(source: String): Int = profile(source).authority
}
