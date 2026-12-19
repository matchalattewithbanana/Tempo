package me.avinas.tempo.data.local.dao

import androidx.room.Query
import me.avinas.tempo.data.local.LocalTimeSql
import me.avinas.tempo.data.stats.CombinedBasicStats
import me.avinas.tempo.data.stats.RawArtistStats
import me.avinas.tempo.data.stats.TopAlbum
import me.avinas.tempo.data.stats.TopTrack

/** Query family inherited by [StatsDao]; split without changing SQL or repository call sites. */
interface StatsFilteredQueries {
    // Content-Type Filtered Stats Queries
    // These exclude podcasts/audiobooks from stats when user has marked them

    @SuppressWarnings("RoomWarnings.QUERY_MISMATCH")
    @Query(
        """
        WITH event_totals AS (
            SELECT le.track_id,
                   COUNT(le.id) as play_count,
                   SUM(le.playDuration) as total_time_ms,
                   MIN(le.timestamp) as first_played,
                   MAX(le.timestamp) as last_played
            FROM listening_events le
            WHERE le.timestamp >= :startTime AND le.timestamp <= :endTime
            GROUP BY le.track_id
        )
        SELECT
            t.id as track_id,
            t.title,
            t.artist,
            t.album,
            COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, '')) as album_art_url,
            et.play_count,
            et.total_time_ms,
            et.first_played,
            et.last_played,
            em.preview_url as preview_url,
            NULL as combined_score
        FROM event_totals et
        INNER JOIN tracks t ON et.track_id = t.id
        LEFT JOIN enriched_metadata em ON t.id = em.track_id
        WHERE (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        ORDER BY play_count DESC, total_time_ms DESC, track_id ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopTracksByPlayCountFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopTrack>

    @SuppressWarnings("RoomWarnings.QUERY_MISMATCH")
    @Query(
        """
        WITH event_totals AS (
            SELECT le.track_id,
                   COUNT(le.id) as play_count,
                   SUM(le.playDuration) as total_time_ms,
                   MIN(le.timestamp) as first_played,
                   MAX(le.timestamp) as last_played
            FROM listening_events le
            WHERE le.timestamp >= :startTime AND le.timestamp <= :endTime
            GROUP BY le.track_id
        )
        SELECT
            t.id as track_id,
            t.title,
            t.artist,
            t.album,
            COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, '')) as album_art_url,
            et.play_count,
            et.total_time_ms,
            et.first_played,
            et.last_played,
            em.preview_url as preview_url,
            NULL as combined_score
        FROM event_totals et
        INNER JOIN tracks t ON et.track_id = t.id
        LEFT JOIN enriched_metadata em ON t.id = em.track_id
        WHERE (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        ORDER BY total_time_ms DESC, play_count DESC, track_id ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopTracksByTimeFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopTrack>

    @SuppressWarnings("RoomWarnings.QUERY_MISMATCH")
    @Query(
        """
        WITH event_totals AS (
            SELECT le.track_id,
                   COUNT(le.id) as play_count,
                   SUM(le.playDuration) as total_time_ms,
                   MIN(le.timestamp) as first_played,
                   MAX(le.timestamp) as last_played
            FROM listening_events le
            WHERE le.timestamp >= :startTime AND le.timestamp <= :endTime
            GROUP BY le.track_id
        ),
        stats AS (
        SELECT
                t.id as track_id,
                t.title,
                t.artist,
                t.album,
                COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, '')) as album_art_url,
                et.play_count,
                et.total_time_ms,
                et.first_played,
                et.last_played,
                em.preview_url as preview_url
            FROM event_totals et
            INNER JOIN tracks t ON et.track_id = t.id
            LEFT JOIN enriched_metadata em ON t.id = em.track_id
            WHERE (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
                AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        ),
        max_values AS (
            SELECT 
                MAX(play_count) as max_plays,
                MAX(total_time_ms) as max_time
            FROM stats
        )
        SELECT 
            stats.*,
            CASE 
                WHEN max_values.max_plays > 0 AND max_values.max_time > 0 THEN
                    (0.5 * CAST(stats.play_count AS REAL) / max_values.max_plays) + 
                    (0.5 * CAST(stats.total_time_ms AS REAL) / max_values.max_time)
                ELSE 0.0
            END as combined_score
        FROM stats
        CROSS JOIN max_values
        ORDER BY combined_score DESC, play_count DESC, total_time_ms DESC, track_id ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopTracksByCombinedScoreFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopTrack>

    @Query(
        """
        SELECT COUNT(DISTINCT t.id) 
        FROM listening_events le
        INNER JOIN tracks t ON le.track_id = t.id
        WHERE le.timestamp >= :startTime AND le.timestamp <= :endTime
            AND (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
    """
    )
    suspend fun getUniqueTracksPlayedCountFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean
    ): Int

    /**
     * Raw grouped artist rows for canonical re-aggregation. Use -1 for a complete ranking;
     * a positive cap is suitable only for explicitly approximate callers.
     */
    @Query(
        """
        WITH $PLAYED_TRACK_TOTALS
        SELECT
            t.artist,
            SUM(et.play_count) as play_count,
            SUM(et.total_time_ms) as total_time_ms,
            COUNT(*) as unique_tracks,
            MIN(et.first_played) as first_played,
            MAX(et.last_played) as last_played
        FROM event_totals et
        INNER JOIN tracks t ON et.track_id = t.id
        WHERE (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        GROUP BY t.artist
        ORDER BY play_count DESC, t.artist ASC
        LIMIT :maxArtists
    """
    )
    suspend fun getAllArtistStatsRawFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        maxArtists: Int = 500
    ): List<RawArtistStats>

    @Query(
        """
        WITH $PLAYED_TRACK_TOTALS
        SELECT
            t.album,
            t.artist,
            COALESCE(MAX(NULLIF(em.album_art_url, '')), MAX(NULLIF(t.album_art_url, ''))) as album_art_url,
            SUM(et.play_count) as play_count,
            SUM(et.total_time_ms) as total_time_ms,
            COUNT(*) as unique_tracks
        $RANKED_ALBUM_GROUPS
        ORDER BY play_count DESC, total_time_ms DESC, t.album ASC, t.artist ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopAlbumsByPlayCountFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopAlbum>

    @Query(
        """
        WITH $PLAYED_TRACK_TOTALS
        SELECT
            t.album,
            t.artist,
            COALESCE(MAX(NULLIF(em.album_art_url, '')), MAX(NULLIF(t.album_art_url, ''))) as album_art_url,
            SUM(et.play_count) as play_count,
            SUM(et.total_time_ms) as total_time_ms,
            COUNT(*) as unique_tracks
        $RANKED_ALBUM_GROUPS
        ORDER BY play_count DESC, total_time_ms DESC, t.album ASC, t.artist ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopAlbumsFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopAlbum>

    @Query(
        """
        WITH $PLAYED_TRACK_TOTALS
        SELECT
            t.album,
            t.artist,
            COALESCE(MAX(NULLIF(em.album_art_url, '')), MAX(NULLIF(t.album_art_url, ''))) as album_art_url,
            SUM(et.play_count) as play_count,
            SUM(et.total_time_ms) as total_time_ms,
            COUNT(*) as unique_tracks
        $RANKED_ALBUM_GROUPS
        ORDER BY total_time_ms DESC, play_count DESC, t.album ASC, t.artist ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopAlbumsByTimeFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopAlbum>

    @SuppressWarnings("RoomWarnings.QUERY_MISMATCH")
    @Query(
        """
        WITH $PLAYED_TRACK_TOTALS,
        stats AS (
            SELECT
                t.album,
                t.artist,
                COALESCE(MAX(NULLIF(em.album_art_url, '')), MAX(NULLIF(t.album_art_url, ''))) as album_art_url,
                SUM(et.play_count) as play_count,
                SUM(et.total_time_ms) as total_time_ms,
                COUNT(*) as unique_tracks
            $RANKED_ALBUM_GROUPS
        ),
        max_values AS (
            SELECT 
                MAX(play_count) as max_plays,
                MAX(total_time_ms) as max_time
            FROM stats
        )
        SELECT 
            stats.*
        FROM stats
        CROSS JOIN max_values
        ORDER BY 
            (CASE 
                WHEN max_values.max_plays > 0 AND max_values.max_time > 0 THEN
                    (0.5 * CAST(stats.play_count AS REAL) / max_values.max_plays) + 
                    (0.5 * CAST(stats.total_time_ms AS REAL) / max_values.max_time)
                ELSE 0.0
            END) DESC,
            stats.play_count DESC,
            stats.total_time_ms DESC, stats.album ASC, stats.artist ASC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getTopAlbumsByCombinedScoreFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int,
        offset: Int
    ): List<TopAlbum>

    @Query(
        """
        $RANKED_ALBUM_COUNT
    """
    )
    suspend fun getUniqueAlbumsCountFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean
    ): Int

    @Query(
        """
        WITH played AS (
            SELECT track_id, COUNT(*) AS plays, SUM(playDuration) AS millis
            FROM listening_events
            WHERE timestamp >= :startTime AND timestamp <= :endTime
            GROUP BY track_id
        ), eligible AS (
            SELECT p.track_id, p.plays, p.millis, t.artist, t.album, t.album_manually_set
            FROM played p
            INNER JOIN tracks t ON p.track_id = t.id
            WHERE (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
              AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        )
        SELECT
            COALESCE(SUM(millis), 0) AS total_time_ms,
            COALESCE(SUM(plays), 0) AS play_count,
            COUNT(*) AS unique_tracks,
            COUNT(DISTINCT artist) AS unique_artists,
            (SELECT COUNT(*) FROM (
                SELECT 1 FROM eligible t
                LEFT JOIN enriched_metadata em ON t.track_id = em.track_id
                WHERE $RANKED_ALBUM_ELIGIBILITY
                GROUP BY t.album, t.artist
                HAVING COUNT(DISTINCT t.track_id) > 1
            )) AS unique_albums
        FROM eligible
    """
    )
    suspend fun getCombinedBasicStatsFiltered(
        startTime: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean
    ): CombinedBasicStats
}
