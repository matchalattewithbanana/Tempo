package me.avinas.tempo.data.local

import me.avinas.tempo.data.local.entities.ListeningEvent

enum class ReconciliationTrackScope {
    SOURCE_DEFAULT,
    COMPATIBLE_ALIASES,

    /** Explicit user-resolved track merge; never match the source track being removed. */
    EXACT_TRACK
}

object ListeningImportPolicy {
    const val SAME_SOURCE_TOLERANCE_MS = 5_000L
    private const val CROSS_SOURCE_TOLERANCE_MS = 60_000L
    private const val MEASURED_OVERLAP_MIN_MS = 15_000L
    private const val IMPORT_RECONCILIATION_LOOKBACK_MS = 900_000L
    private const val SPOTIFY_LOOKBACK_MS = 900_000L
    private const val SPOTIFY_END_TOLERANCE_MS = 15_000L
    private const val YOUTUBE_LOOKBACK_MS = 240_000L
    private const val SPOTIFY_LIVE = "com.spotify.music"
    private const val SPOTIFY_RECENT = "com.spotify.music.import"
    private const val SPOTIFY_EXPORT = "com.spotify.music.import.json"
    private const val LASTFM_IMPORT = "fm.last.import"
    private const val LASTFM_PROMOTED = "fm.last.import.promoted"
    const val YOUTUBE_EXPORT = "com.google.android.apps.youtube.music.import.json"

    data class Play(
        val timestamp: Long,
        val endTimestamp: Long?,
        val duration: Long,
        val source: String,
        val sessionId: String?
    ) {
        internal val profile: SourceProfile = SourceAuthority.profile(source)
        val authority: Int = profile.authority

        constructor(event: ListeningEvent) : this(
            event.timestamp,
            event.endTimestamp,
            event.playDuration,
            event.source,
            event.sessionId
        )
    }

    fun searchPadding(source: String): Long = when (source) {
        SPOTIFY_LIVE, SPOTIFY_RECENT, SPOTIFY_EXPORT -> SPOTIFY_LOOKBACK_MS
        YOUTUBE_EXPORT -> YOUTUBE_LOOKBACK_MS
        // Query an indexed window large enough to compare actual intervals.
        // The old 60-second lookup hid overlapping plays whose starts drifted
        // farther apart even when both sources described the same listening time.
        else -> if (SourceAuthority.profile(source).isImport) {
            IMPORT_RECONCILIATION_LOOKBACK_MS
        } else {
            CROSS_SOURCE_TOLERANCE_MS
        }
    }

    /**
     * Measured live intervals can overlap an earlier export whose start is more
     * than a minute away. Use the same bounded import window in either direction;
     * point-only observed events retain the smaller low-latency window.
     */
    fun searchPadding(play: Play): Long =
        if (play.authority >= 90 && explicitMeasuredEnd(play) != null) {
            maxOf(searchPadding(play.source), IMPORT_RECONCILIATION_LOOKBACK_MS)
        } else {
            searchPadding(play.source)
        }

    /**
     * Retain the play when an imported duration contradicts its explicit time bounds.
     * A missing duration remains unknown. Observed phone and desktop sessions carry
     * their own timing semantics and do not go through this repair.
     */
    fun normalizeTiming(event: ListeningEvent): ListeningEvent {
        if (!SourceAuthority.profile(event.source).isImport) return event
        val end = event.endTimestamp
        val validEnd = end?.takeIf { it >= event.timestamp }
        val elapsed =
            if (validEnd != null && event.timestamp >= 0L) {
                validEnd - event.timestamp
            } else if (end != null && validEnd == null) {
                0L
            } else {
                Long.MAX_VALUE
            }
        val duration = event.playDuration.coerceIn(0L, elapsed)
        if (duration == event.playDuration && end == validEnd) return event

        val completion = when {
            duration == 0L -> 0
            else -> (event.completionPercentage * (duration.toDouble() / event.playDuration))
                .toInt().coerceIn(0, 100)
        }
        return event.copy(
            playDuration = duration,
            endTimestamp = validEnd,
            completionPercentage = completion
        )
    }

    /** A smaller distance is a closer match. Null means the candidate is a separate play. */
    fun matchDistance(first: Play, second: Play): Long? {
        val sameSource = first.source == second.source
        val startDistance = distance(first.timestamp, second.timestamp)
        if (sameSource) {
            if (!first.sessionId.isNullOrBlank() && !second.sessionId.isNullOrBlank() &&
                first.sessionId != second.sessionId
            ) {
                return null
            }
            if (first.source.startsWith("desktop:")) {
                return startDistance.takeIf {
                    DesktopObservedReplayPolicy.isSamePlay(first.timestamp, second.timestamp)
                }
            }
            // These providers supply stable event anchors, not noisy samples.
            // A distinct anchor is another observation even if only seconds away.
            if (first.source == SPOTIFY_RECENT || isLastFm(first.source)) {
                return 0L.takeIf { first.timestamp == second.timestamp }
            }
            if (first.source == SPOTIFY_EXPORT && first.endTimestamp != null &&
                second.endTimestamp != null && first.duration > 0L && second.duration > 0L
            ) {
                // Spotify's older StreamingHistory uses minute-precision UTC
                // endTime; extended endsong uses seconds. Identical audio can
                // therefore have end anchors up to 59s apart even though
                // ms_played matches. Require near-identical measured durations
                // AND significant real-time overlap to protect fast replays.
                // A legacy StreamingHistory end anchor is rounded to a minute.
                // Do not conflate two independently timed, second-precision plays.
                val hasMinuteAnchor = first.endTimestamp % 60_000L == 0L ||
                    second.endTimestamp % 60_000L == 0L
                val endDistance = distance(first.endTimestamp, second.endTimestamp)
                val overlap = minOf(first.endTimestamp, second.endTimestamp) -
                    maxOf(first.timestamp, second.timestamp)
                val shorter = minOf(first.duration, second.duration)
                if (hasMinuteAnchor && endDistance <= 60_000L &&
                    distance(first.duration, second.duration) <= 2_000L &&
                    overlap >= MEASURED_OVERLAP_MIN_MS && overlap >= shorter / 2L
                ) {
                    return endDistance
                }
            }
            if (first.source == YOUTUBE_EXPORT && (first.duration == 0L || second.duration == 0L)) {
                // Older imports shifted timestamp back by a guessed duration. The Takeout
                // timestamp in endTimestamp still identifies the original activity.
                val firstAnchor = first.endTimestamp ?: first.timestamp
                val secondAnchor = second.endTimestamp ?: second.timestamp
                return 0L.takeIf { firstAnchor == secondAnchor }
            }
            val firstEnd = explicitMeasuredEnd(first)
            val secondEnd = explicitMeasuredEnd(second)
            if (firstEnd != null && secondEnd != null &&
                minOf(firstEnd, secondEnd) <= maxOf(first.timestamp, second.timestamp)
            ) {
                return null
            }
            return startDistance.takeIf { it <= SAME_SOURCE_TOLERANCE_MS }
        }

        // An unfamiliar package may be a real player selected by the listener.
        // Keep it separate until there is a trusted mapping for its source.
        if (first.profile == SourceProfile.UNATTRIBUTED ||
            second.profile == SourceProfile.UNATTRIBUTED
        ) {
            return null
        }

        // Archive promotion and regular Last.fm import describe the same original
        // scrobble timestamps. Never let a nearby, distinct anchor suppress one.
        if (isLastFm(first.source) && isLastFm(second.source)) {
            return 0L.takeIf { first.timestamp == second.timestamp }
        }

        // Independent live clients can really play concurrently.
        if (first.authority >= 90 && second.authority >= 90) return null

        if (first.source == SPOTIFY_RECENT || second.source == SPOTIFY_RECENT) {
            val recent = if (first.source == SPOTIFY_RECENT) first else second
            val measured = if (first.source == SPOTIFY_RECENT) second else first
            if (measured.source == SPOTIFY_LIVE || measured.source == SPOTIFY_EXPORT) {
                val end = measured.endTimestamp?.takeIf { it > measured.timestamp }
                    ?: measured.duration.takeIf {
                        it > 0L &&
                            measured.timestamp <= Long.MAX_VALUE - it
                    }
                        ?.let { measured.timestamp + it }
                if (end != null) {
                    return distance(recent.timestamp, end).takeIf { it <= SPOTIFY_END_TOLERANCE_MS }
                }
            }
        }

        val firstEnd = explicitMeasuredEnd(first)
        val secondEnd = explicitMeasuredEnd(second)
        if (firstEnd != null && secondEnd != null) {
            val overlap = minOf(firstEnd, secondEnd) - maxOf(first.timestamp, second.timestamp)
            val shorter = minOf(first.duration, second.duration)
            // A timestamp near the other play's start is not sufficient: two
            // consecutive sessions can occur within 60 seconds. Demand a
            // meaningful interval overlap to preserve real fast replays.
            if (overlap < MEASURED_OVERLAP_MIN_MS || overlap < shorter / 2L) return null
            return minOf(startDistance, distance(firstEnd, secondEnd))
        }
        // A scrobble with no measured interval cannot establish whether a
        // farther-away timestamp describes the same play or an actual replay.
        return startDistance.takeIf { it <= CROSS_SOURCE_TOLERANCE_MS }
    }

    private fun isLastFm(source: String): Boolean =
        source == LASTFM_IMPORT || source == LASTFM_PROMOTED

    private fun explicitMeasuredEnd(play: Play): Long? = play.endTimestamp?.takeIf {
        (play.authority >= 70 || play.profile == SourceProfile.UNATTRIBUTED) &&
            play.duration > 0L && play.timestamp >= 0L && it > play.timestamp
    }

    private fun distance(first: Long, second: Long): Long {
        val difference = maxOf(first, second) - minOf(first, second)
        return if (difference < 0L) Long.MAX_VALUE else difference
    }
}
