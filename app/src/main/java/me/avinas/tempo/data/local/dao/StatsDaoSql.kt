package me.avinas.tempo.data.local.dao

// Album identity is the stored (title, artist) pair. The selected period and content
// filters must contain at least two distinct eligible tracks for that pair.
// Explicit membership takes precedence over a provider's old single-release classification.
internal const val RANKED_ALBUM_ELIGIBILITY = """
    t.album IS NOT NULL AND TRIM(t.album) != ''
    AND (t.album_manually_set = 1 OR em.release_type IS NULL OR LOWER(em.release_type) != 'single')
"""

// One row per played track, before joining unique enrichment or grouping by album/artist.
internal const val PLAYED_TRACK_TOTALS = """
    event_totals AS (
        SELECT le.track_id, COUNT(le.id) AS play_count,
               SUM(le.playDuration) AS total_time_ms,
               MIN(le.timestamp) AS first_played,
               MAX(le.timestamp) AS last_played
        FROM listening_events le
        WHERE le.timestamp >= :startTime AND le.timestamp <= :endTime
        GROUP BY le.track_id
    )
"""
internal const val RANKED_ALBUM_GROUPS = """
    FROM event_totals et
    INNER JOIN tracks t ON et.track_id = t.id
    LEFT JOIN enriched_metadata em ON t.id = em.track_id
    WHERE $RANKED_ALBUM_ELIGIBILITY
      AND (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
      AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
    GROUP BY t.album, t.artist
    HAVING COUNT(*) > 1
"""
internal const val RANKED_ALBUM_COUNT =
    "WITH $PLAYED_TRACK_TOTALS SELECT COUNT(*) FROM (SELECT 1 $RANKED_ALBUM_GROUPS)"
