package me.avinas.tempo.data.lastfm

import me.avinas.tempo.data.local.entities.Track

/** A scrobble verifies a play occurred. Its timestamp does not establish time listened. */
internal suspend fun lastFmTrackLength(
    track: Track,
    providerLength: Long? = null,
    enrichedLength: suspend () -> Long?
): Long? {
    val stored = track.duration?.takeIf { it > 0 }
    if (track.durationManuallySet || stored != null) return stored
    return providerLength?.takeIf { it > 0 } ?: enrichedLength()?.takeIf { it > 0 }
}
