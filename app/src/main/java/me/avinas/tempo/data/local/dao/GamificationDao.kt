package me.avinas.tempo.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.LocalTimeSql
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.local.entities.UserLevel

@Dao
interface GamificationDao {
    // UserLevel
    @Query("SELECT * FROM user_level WHERE id = 1")
    suspend fun getUserLevel(): UserLevel?

    @Query("SELECT * FROM user_level WHERE id = 1")
    fun observeUserLevel(): Flow<UserLevel?>

    @Upsert
    suspend fun upsertUserLevel(userLevel: UserLevel)

    // Badges
    @Query("SELECT * FROM badges ORDER BY earned_at DESC")
    suspend fun getAllBadges(): List<Badge>

    @Query("SELECT * FROM badges WHERE is_earned = 1 ORDER BY earned_at DESC")
    suspend fun getEarnedBadges(): List<Badge>

    @Query(
        "SELECT * FROM badges ORDER BY is_earned DESC, stars DESC, category ASC, max_progress ASC"
    )
    fun observeAllBadges(): Flow<List<Badge>>

    @Query("SELECT * FROM badges WHERE is_earned = 1 ORDER BY earned_at DESC")
    fun observeEarnedBadges(): Flow<List<Badge>>

    @Query(
        "SELECT * FROM badges WHERE is_earned = 1 AND is_acknowledged = 0 ORDER BY earned_at DESC"
    )
    fun observeUnacknowledgedBadges(): Flow<List<Badge>>

    @Query("UPDATE badges SET is_acknowledged = 1 WHERE badge_id IN (:badgeIds)")
    suspend fun markBadgesAsAcknowledged(badgeIds: List<String>)

    @Query("SELECT * FROM badges WHERE is_earned = 1 ORDER BY earned_at DESC LIMIT :limit")
    fun observeRecentBadges(limit: Int = 3): Flow<List<Badge>>

    @Query("SELECT * FROM badges WHERE badge_id = :badgeId")
    suspend fun getBadgeById(badgeId: String): Badge?

    @Upsert
    suspend fun upsertBadge(badge: Badge)

    @Upsert
    suspend fun upsertBadges(badges: List<Badge>)

    @Query("SELECT COUNT(*) FROM badges WHERE is_earned = 1")
    suspend fun getEarnedBadgeCount(): Int

    @Query("SELECT COUNT(*) FROM badges")
    suspend fun getTotalBadgeCount(): Int

    // XP Calculation helpers (queries against listening_events)

    /** Counts audible XP-eligible plays, with separate per-track and per-local-day caps per tier. */
    @Query(
        """
        SELECT COALESCE(SUM(full_count), 0) AS fullPlays, COALESCE(SUM(partial_count), 0) AS partialPlays FROM (
            SELECT MIN(SUM(CASE WHEN completionPercentage >= 80 THEN 1 ELSE 0 END), 3) AS full_count,
                   MIN(SUM(CASE WHEN completionPercentage < 80 THEN 1 ELSE 0 END), 3) AS partial_count
            FROM listening_events
            WHERE completionPercentage >= 30
              AND (volume_level IS NULL OR volume_level > 0)
            GROUP BY track_id, ${LocalTimeSql.LOCAL_DAY}
        )
        """
    )
    suspend fun getXpPlayCounts(): XpPlayCounts

    /** Shared badge totals: one history scan and a single SQLite statement snapshot. */
    @Query(
        """
        SELECT COUNT(*) AS totalPlays,
            COALESCE(SUM(playDuration), 0) AS totalTimeMs,
            COUNT(CASE WHEN ${LocalTimeSql.LOCAL_HOUR} >= 0
                         AND ${LocalTimeSql.LOCAL_HOUR} < 5 THEN 1 END) AS nightPlays,
            COUNT(CASE WHEN ${LocalTimeSql.LOCAL_HOUR} >= 5
                         AND ${LocalTimeSql.LOCAL_HOUR} < 8 THEN 1 END) AS morningPlays
        FROM listening_events
        """
    )
    suspend fun getBadgeListeningTotals(): BadgeListeningTotals

    /** Total listening time in milliseconds */
    @Query("SELECT COALESCE(SUM(playDuration), 0) FROM listening_events")
    suspend fun getTotalListeningTimeMs(): Long

    /** Total play count */
    @Query("SELECT COUNT(*) FROM listening_events")
    suspend fun getTotalPlayCount(): Int

    /**
     * Count unique artists across all listening history.
     *
     * Attribution goes through the track_artists junction, matching
     * StatsDao.getTopArtistsByPlayCount. Counting the raw tracks.artist display string
     * instead treated a duet ("A, B") as one extra, distinct artist and never credited
     * the individual collaborators.
     *
     * Feeds XP, level, badges and the profile's artist total, so correcting it re-bases
     * those numbers for existing users on the next recompute.
     */
    @Query(
        """
        SELECT COUNT(DISTINCT ta.artist_id)
        FROM listening_events le
        INNER JOIN track_artists ta ON ta.track_id = le.track_id
        WHERE (le.volume_level IS NULL OR le.volume_level > 0)
    """
    )
    suspend fun getUniqueArtistCount(): Int

    /** Count unique genres listened to */
    @Query(
        """
        SELECT COUNT(DISTINCT em.genres) 
        FROM listening_events le 
        JOIN tracks t ON le.track_id = t.id
        LEFT JOIN enriched_metadata em ON em.track_id = t.id
        WHERE em.genres IS NOT NULL AND em.genres != ''
    """
    )
    suspend fun getUniqueGenreCount(): Int

    /** Count plays between specific hours (for Night Owl / Early Bird) using local time */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events 
        WHERE ${LocalTimeSql.LOCAL_HOUR} >= :startHour 
        AND ${LocalTimeSql.LOCAL_HOUR} < :endHour
    """
    )
    suspend fun getPlayCountBetweenHours(startHour: Int, endHour: Int): Int

    /** Get all distinct listening dates for streak calculation */
    @Query(
        """
        SELECT DISTINCT ${LocalTimeSql.LOCAL_DAY} as listen_date 
        FROM listening_events 
        ORDER BY listen_date DESC
    """
    )
    suspend fun getDistinctListeningDates(): List<String>

    /**
     * Timezone offset of the most recent play, used to anchor "today" for streaks.
     *
     * Counting against the device's date alone drops the newest day when a traveller's recorded
     * day is ahead of the phone's (flying west) and can skip one when it is behind (flying east).
     * Indexed by `index_listening_events_timestamp_track_id`, so this is a single-row lookup.
     */
    @Query("SELECT tz_offset_minutes FROM listening_events ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestListeningOffsetMinutes(): Int?

    /** Get longest listening session duration in milliseconds */
    @Query(
        """
        SELECT COALESCE(MAX(session_total), 0) FROM (
            SELECT session_id, SUM(playDuration) as session_total 
            FROM listening_events 
            WHERE session_id IS NOT NULL 
            GROUP BY session_id
        )
    """
    )
    suspend fun getLongestSessionMs(): Long

    /**
     * Count distinct listening sessions that lasted 3+ hours (a "marathon").
     * A session is grouped by session_id; its total play duration must reach
     * 10,800,000 ms (3 hours). Used by the Marathon badge.
     */
    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT session_id
            FROM listening_events
            WHERE session_id IS NOT NULL
            GROUP BY session_id
            HAVING SUM(playDuration) >= 10800000
        )
    """
    )
    suspend fun getMarathonSessionCount(): Int

    // Daily Challenges
    @Query("SELECT * FROM daily_challenges WHERE date = :date ORDER BY difficulty ASC")
    fun observeChallengesForDate(date: String): Flow<List<DailyChallenge>>

    @Query("SELECT * FROM daily_challenges WHERE date = :date ORDER BY difficulty ASC")
    suspend fun getChallengesForDate(date: String): List<DailyChallenge>

    @Upsert
    suspend fun upsertChallenge(challenge: DailyChallenge)

    @Upsert
    suspend fun upsertChallenges(challenges: List<DailyChallenge>)

    /**
     * Insert freshly generated challenges, silently ignoring any whose (challenge_id, date)
     * already exists. Backed by the unique index added in schema 54, this makes generation
     * idempotent even if ChallengeWorker and the Profile screen race at midnight.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChallengesIgnore(challenges: List<DailyChallenge>): LongArray

    /** Delete challenges older than [cutoffDate] (YYYY-MM-DD). See prune in GamificationWorker. */
    @Query("DELETE FROM daily_challenges WHERE date < :cutoffDate")
    suspend fun deleteChallengesOlderThan(cutoffDate: String): Int

    /** Total xp_reward of completed challenges older than [cutoffDate] (about to be pruned). */
    @Query(
        "SELECT COALESCE(SUM(xp_reward), 0) FROM daily_challenges WHERE is_completed = 1 AND date < :cutoffDate"
    )
    suspend fun sumCompletedXpBefore(cutoffDate: String): Long

    /** Add [xp] to the banked (pruned-challenge) XP offset carried in user_level. */
    @Query(
        "UPDATE user_level SET banked_challenge_xp = COALESCE(banked_challenge_xp, 0) + :xp WHERE id = 1"
    )
    suspend fun addBankedChallengeXp(xp: Long)

    /** Wipe the challenge table. Only used by migration 53->54 to dedupe before the unique index. */
    @Query("DELETE FROM daily_challenges")
    suspend fun deleteAllChallenges()

    @Query("SELECT COUNT(*) FROM daily_challenges WHERE date = :date AND is_completed = 1")
    suspend fun getCompletedChallengeCount(date: String): Int

    @Query("SELECT * FROM daily_challenges WHERE is_completed = 1")
    suspend fun getAllCompletedChallenges(): List<DailyChallenge>

    @Query("SELECT COALESCE(SUM(xp_reward), 0) FROM daily_challenges WHERE is_completed = 1")
    suspend fun sumCompletedChallengeXp(): Long

    // Challenge Progress Trackers (since start of day)

    @Query(
        """
                SELECT COUNT(*) FROM listening_events
                WHERE timestamp >= :startOfDayMs AND timestamp < :endOfDayMs
                    AND (volume_level IS NULL OR volume_level > 0)
        """
    )
    suspend fun getTodayPlayCount(startOfDayMs: Long, endOfDayMs: Long): Int

    /**
     * Count distinct artists heard today ("Broad Horizons" / variety_artists challenge).
     *
     * Attribution goes through the canonical track_artists junction, so a collaboration
     * (e.g. "Arijit Singh, Shreya Ghoshal") counts as two artists rather than one raw string.
     * All roles count, matching how StatsDao.getTopArtistsByPlayCount ranks artists.
     */
    @Query(
        """
        SELECT COUNT(DISTINCT ta.artist_id)
        FROM listening_events le
        INNER JOIN track_artists ta ON ta.track_id = le.track_id
        WHERE le.timestamp >= :startOfDayMs AND le.timestamp < :endOfDayMs
          AND (le.volume_level IS NULL OR le.volume_level > 0)
    """
    )
    suspend fun getTodayUniqueArtists(startOfDayMs: Long, endOfDayMs: Long): Int

    @Query(
        """
        SELECT COALESCE(SUM(playDuration), 0) FROM listening_events
        WHERE timestamp >= :startOfDayMs AND timestamp < :endOfDayMs
          AND (volume_level IS NULL OR volume_level > 0)
    """
    )
    suspend fun getTodayListeningTimeMs(startOfDayMs: Long, endOfDayMs: Long): Long

    /**
     * Count distinct individual genres heard today (variety/discovery genre tracking).
     *
     * Genres are stored as '|||'-delimited strings (e.g. "rock|||pop|||indie") and the
     * generation side (ChallengeRepository) splits combos into individual genres via
     * Converters.repairListColumnValue. This query expands each combo into its segments and
     * counts distinct values, so progress matches what the user actually explored rather than
     * counting only a track's primary genre. Falls back to `tags` when `genres` is empty -
     * the same COALESCE getTopGenresRaw uses to pick a target.
     */
    @Query(
        """
        WITH RECURSIVE
        genre_sources AS (
            SELECT DISTINCT COALESCE(NULLIF(em.genres, ''), NULLIF(em.tags, '')) AS encoded
            FROM listening_events le
            JOIN enriched_metadata em ON em.track_id = le.track_id
            WHERE le.timestamp >= :startOfDayMs
              AND (le.volume_level IS NULL OR le.volume_level > 0)
        ),
        parts(remaining, genre) AS (
            SELECT encoded, NULL FROM genre_sources WHERE encoded IS NOT NULL
            UNION ALL
            SELECT CASE WHEN INSTR(remaining, '|||') > 0
                        THEN SUBSTR(remaining, INSTR(remaining, '|||') + 3) ELSE '' END,
                   LOWER(TRIM(CASE WHEN INSTR(remaining, '|||') > 0
                        THEN SUBSTR(remaining, 1, INSTR(remaining, '|||') - 1)
                        ELSE remaining END, ' "'))
            FROM parts
            WHERE remaining != ''
        )
        SELECT COUNT(DISTINCT genre) FROM parts WHERE genre != ''
    """
    )
    suspend fun getTodayUniqueGenres(startOfDayMs: Long): Int

    /**
     * Count distinct individual genres heard today that the user had never heard before today
     * ("Sound Explorer" / discovery_genres challenge) - the genre analogue of getTodayNewArtists.
     *
     * A genre counts only if it has no listening event before today. Strip surrounding
     * quotes before comparing and split each distinct stored tag set using SQLite core
     * functions so this also works on Android builds without the JSON extension.
     */
    @Query(
        """
        WITH RECURSIVE
        played_tracks AS (
            SELECT DISTINCT track_id, CASE WHEN timestamp < :startOfDayMs THEN 0 ELSE 1 END AS today
            FROM listening_events
            WHERE timestamp < :endOfDayMs
              AND (timestamp < :startOfDayMs OR volume_level IS NULL OR volume_level > 0)
        ),
        genre_sources AS (
            SELECT DISTINCT COALESCE(NULLIF(em.genres, ''), NULLIF(em.tags, '')) AS encoded, p.today
            FROM played_tracks p
            JOIN enriched_metadata em ON em.track_id = p.track_id
        ),
        parts(remaining, genre, today) AS (
            SELECT encoded, NULL, today FROM genre_sources WHERE encoded IS NOT NULL
            UNION ALL
            SELECT CASE WHEN INSTR(remaining, '|||') > 0
                        THEN SUBSTR(remaining, INSTR(remaining, '|||') + 3) ELSE '' END,
                   LOWER(TRIM(CASE WHEN INSTR(remaining, '|||') > 0
                        THEN SUBSTR(remaining, 1, INSTR(remaining, '|||') - 1)
                        ELSE remaining END, ' "')),
                   today
            FROM parts
            WHERE remaining != ''
        )
        SELECT COUNT(*) FROM (
            SELECT genre
            FROM parts
            WHERE genre != ''
            GROUP BY genre
            HAVING MIN(today) = 1
        )
    """
    )
    suspend fun getTodayNewGenres(startOfDayMs: Long, endOfDayMs: Long): Int

    /**
     * Count artists heard today for the first time ever (never heard before today).
     * Used by the "Talent Scout" / discovery_artists challenge.
     *
     * Attribution goes through track_artists, so an artist who only appears on a
     * collaboration today still counts as newly discovered.
     */
    @Query(
        """
        SELECT COUNT(DISTINCT ta.artist_id)
        FROM listening_events le
        INNER JOIN track_artists ta ON ta.track_id = le.track_id
        WHERE le.timestamp >= :startOfDayMs AND le.timestamp < :endOfDayMs
          AND (le.volume_level IS NULL OR le.volume_level > 0)
          AND ta.artist_id NOT IN (
              SELECT DISTINCT ta2.artist_id
              FROM listening_events le2
              INNER JOIN track_artists ta2 ON ta2.track_id = le2.track_id
              WHERE le2.timestamp < :startOfDayMs
          )
    """
    )
    suspend fun getTodayNewArtists(startOfDayMs: Long, endOfDayMs: Long): Int

    /**
     * Count today's plays of tracks crediting [artistName] ("Deep Dive" / explore_artist challenge).
     *
     * [artistName] is the challenge target, sourced from StatsDao.getTopArtistsByPlayCount,
     * which resolves individual artists through the track_artists junction. This query must use
     * the same junction: matching the raw tracks.artist display string meant a duet such as
     * "Arijit Singh, Shreya Ghoshal" counted for neither artist, making the challenge
     * unachievable for anyone who listens mostly to collaborations.
     * All roles count, matching getTopArtistsByPlayCount.
     */
    @Query(
        """
        SELECT COUNT(*)
        FROM listening_events le
        INNER JOIN track_artists ta ON ta.track_id = le.track_id
        INNER JOIN artists a ON a.id = ta.artist_id
        WHERE le.timestamp >= :startOfDayMs AND le.timestamp < :endOfDayMs
          AND (le.volume_level IS NULL OR le.volume_level > 0)
          AND LOWER(TRIM(a.name)) = LOWER(TRIM(:artistName))
    """
    )
    suspend fun getTodayPlayCountForArtist(
        startOfDayMs: Long,
        endOfDayMs: Long,
        artistName: String
    ): Int

    /**
     * Count today's plays of tracks tagged with [genre] ("Genre Focus" / explore_genre challenge).
     *
     * [genre] is the challenge target, sourced from StatsDao.getTopGenresRaw, whose `genre`
     * column is a whole '|||'-delimited combo (e.g. "Pop|||dance pop"). Matching that combo
     * verbatim against em.genres found nothing, and the target rendered as
     * "Genre Focus: Pop|||dance pop", so the challenge was unachievable. [genre] is now a
     * single genre (see ChallengeRepository), matched as one whole '|||'-delimited segment:
     * padding both sides with the delimiter and using LIKE stops "pop" matching "k-pop"
     * or "dance pop".
     *
     * The COALESCE mirrors getTopGenresRaw exactly, so a genre it sourced from tags stays
     * countable, and the two REPLACEs tolerate the legacy " jazz ||| pop " padding that
     * Converters.repairListColumnValue strips on the Kotlin side.
     */
    @Query(
        """
        SELECT COUNT(*)
        FROM listening_events le
        LEFT JOIN enriched_metadata em ON em.track_id = le.track_id
        WHERE le.timestamp >= :startOfDayMs AND le.timestamp < :endOfDayMs
          AND (le.volume_level IS NULL OR le.volume_level > 0)
          AND REPLACE(
                  REPLACE(
                      '|||' || LOWER(COALESCE(NULLIF(em.genres, ''), NULLIF(em.tags, ''))) || '|||',
                      ' |||', '|||'
                  ),
                  '||| ', '|||'
              ) LIKE '%|||' || LOWER(TRIM(:genre)) || '|||%'
    """
    )
    suspend fun getTodayPlayCountForGenre(startOfDayMs: Long, endOfDayMs: Long, genre: String): Int

    /** Count plays today between specific hours (for Early Bird / Night Owl challenges) */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events 
        WHERE timestamp >= :startOfDayMs AND timestamp < :endOfDayMs
        AND (volume_level IS NULL OR volume_level > 0)
        AND ${LocalTimeSql.LOCAL_HOUR} >= :startHour 
        AND ${LocalTimeSql.LOCAL_HOUR} < :endHour
    """
    )
    suspend fun getTodayPlayCountBetweenHours(
        startOfDayMs: Long,
        endOfDayMs: Long,
        startHour: Int,
        endHour: Int
    ): Int
}

data class XpPlayCounts(val fullPlays: Int, val partialPlays: Int)

data class BadgeListeningTotals(
    val totalPlays: Int,
    val totalTimeMs: Long,
    val nightPlays: Int,
    val morningPlays: Int
)
