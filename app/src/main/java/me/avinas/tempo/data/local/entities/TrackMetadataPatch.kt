package me.avinas.tempo.data.local.entities

/**
 * Non-destructive metadata supplied by identity resolution. Missing provider IDs
 * are gaps, not identity claims. Nonblank identifiers are kept byte-for-byte.
 */
data class TrackMetadataPatch(
    val spotifyId: String? = null,
    val musicbrainzId: String? = null,
    val youtubeId: String? = null,
    val album: String? = null,
    val duration: Long? = null
) {
    internal fun applyTo(current: Track): Track {
        fun providerId(stored: String?, incoming: String?): String? {
            if (incoming.isNullOrBlank()) return stored
            check(stored.isNullOrBlank() || stored == incoming) {
                "Track identity changed during metadata backfill"
            }
            return if (stored.isNullOrBlank()) incoming else stored
        }
        return current.copy(
            spotifyId = providerId(current.spotifyId, spotifyId),
            musicbrainzId = providerId(current.musicbrainzId, musicbrainzId),
            youtubeId = providerId(current.youtubeId, youtubeId),
            album = if (current.albumManuallySet) current.album else current.album ?: album,
            duration = if (current.durationManuallySet) {
                current.duration
            } else {
                current.duration
                    ?: duration
            }
        )
    }
}
