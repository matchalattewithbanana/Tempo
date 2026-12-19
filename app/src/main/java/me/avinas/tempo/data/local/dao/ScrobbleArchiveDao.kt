package me.avinas.tempo.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.mergeArchiveTimestamps

/**
 * DAO for scrobble archive operations.
 *
 * The archive stores compressed scrobble data for long-tail tracks
 * that don't affect leaderboard rankings but preserve complete history.
 */
@Dao
interface ScrobbleArchiveDao {
    companion object {
        // Batch size for bulk operations
        const val BATCH_SIZE = 100
    }

    // Basic CRUD Operations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(archive: ScrobbleArchive): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(archives: List<ScrobbleArchive>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(archive: ScrobbleArchive): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(archives: List<ScrobbleArchive>): List<Long>

    @Update
    suspend fun update(archive: ScrobbleArchive)

    @Delete
    suspend fun delete(archive: ScrobbleArchive)

    @Query("DELETE FROM scrobbles_archive WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM scrobbles_archive WHERE import_id = :importId")
    suspend fun deleteByImportId(importId: Long): Int

    // Query Operations
    @Query("SELECT * FROM scrobbles_archive WHERE id = :id")
    suspend fun getById(id: Long): ScrobbleArchive?

    @Query("SELECT * FROM scrobbles_archive WHERE track_hash = :trackHash LIMIT 1")
    suspend fun getByTrackHash(trackHash: String): ScrobbleArchive?

    @Query(
        "SELECT DISTINCT album_art_url FROM scrobbles_archive WHERE album_art_url LIKE 'file://%'"
    )
    suspend fun getLocalArtworkUrls(): List<String>

    @Query(
        """
        UPDATE scrobbles_archive SET album_art_url = :url, updated_at = :now
        WHERE track_hash = :trackHash AND NULLIF(album_art_url, '') IS NULL
    """
    )
    suspend fun fillMissingArtwork(trackHash: String, url: String, now: Long): Int

    @Query("SELECT * FROM scrobbles_archive ORDER BY play_count DESC")
    suspend fun getAll(): List<ScrobbleArchive>

    @Query("SELECT * FROM scrobbles_archive ORDER BY play_count DESC")
    fun observeAll(): Flow<List<ScrobbleArchive>>

    /**
     * Keyset page of archive rows for backup export.
     * Rows are fetched in id order, page after page, so the full archive
     * (200K+ rows for large Last.fm histories) is never materialized in
     * memory at once. Pass the last seen id as [afterId], starting at 0.
     *
     * [maxId] caps the scan at the snapshot boundary captured before the export
     * began, so rows inserted by a concurrent import/tracking during the backup
     * are excluded from the archive.
     */
    @Query(
        "SELECT * FROM scrobbles_archive WHERE id > :afterId AND id <= :maxId ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getArchivePage(afterId: Long, maxId: Long, limit: Int): List<ScrobbleArchive>

    /** Repair scans must not depend on the possibly incorrect date bounds. */
    @Query(
        """
        SELECT id, timestamps_blob, play_count, first_scrobble, last_scrobble
        FROM scrobbles_archive WHERE id > :afterId AND id <= :maxId
        ORDER BY id ASC LIMIT :limit
    """
    )
    suspend fun getArchiveRepairPage(afterId: Long, maxId: Long, limit: Int): List<ArchiveRepairRow>

    /** Compare-and-set only the summary; never overwrite metadata or a concurrent import. */
    @Query(
        """
        UPDATE scrobbles_archive SET play_count = :count, first_scrobble = :first,
            last_scrobble = :last, updated_at = :now
        WHERE id = :id AND timestamps_blob = :blob AND play_count = :oldCount
            AND first_scrobble = :oldFirst AND last_scrobble = :oldLast
    """
    )
    suspend fun repairArchiveSummary(
        id: Long,
        blob: ByteArray,
        oldCount: Int,
        oldFirst: Long,
        oldLast: Long,
        count: Int,
        first: Long,
        last: Long,
        now: Long
    ): Int

    /** Highest archive row id at the moment of the call — export snapshot boundary. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM scrobbles_archive")
    suspend fun getMaxArchiveId(): Long

    /** Room invalidates this lightweight query on archive writes, including restore. */
    @Query("SELECT EXISTS(SELECT 1 FROM scrobbles_archive)")
    fun observeArchiveWrites(): Flow<Boolean>

    @Query(
        "SELECT COUNT(*) AS tracks, COALESCE(SUM(play_count), 0) AS plays FROM scrobbles_archive"
    )
    suspend fun getArchiveSummary(): ArchiveSummary

    @Query("SELECT COUNT(*) FROM scrobbles_archive")
    suspend fun getTotalCount(): Int

    @Query("SELECT COALESCE(SUM(play_count), 0) FROM scrobbles_archive")
    suspend fun getTotalPlayCount(): Long

    // Search Operations
    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE track_title LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun searchByTitle(query: String, limit: Int = 50): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE artist_name LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun searchByArtist(query: String, limit: Int = 50): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE (track_title LIKE '%' || :query || '%' COLLATE NOCASE
               OR artist_name LIKE '%' || :query || '%' COLLATE NOCASE)
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun search(query: String, limit: Int = 50): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE LOWER(artist_name) = LOWER(:artist) 
        AND LOWER(track_title) = LOWER(:title)
        LIMIT 1
    """
    )
    suspend fun findByArtistAndTitle(artist: String, title: String): ScrobbleArchive?

    /**
     * Rows for a normalized artist name, for artist merge rewriting archived scrobbles to the
     * canonical identity.
     */
    @Query("SELECT * FROM scrobbles_archive WHERE artist_name_normalized = :artistNormalized")
    suspend fun getByArtistNormalized(artistNormalized: String): List<ScrobbleArchive>

    // Date Range Queries

    /** Bounded candidate scan for the per-play history timeline. */
    @Query(
        """
        SELECT * FROM scrobbles_archive
        WHERE id > :afterId AND id <= :maxId
          AND first_scrobble <= :endTime AND last_scrobble >= :startTime
          AND (:searchQuery IS NULL OR track_title LIKE '%' || :searchQuery || '%'
              OR artist_name LIKE '%' || :searchQuery || '%'
              OR album_name LIKE '%' || :searchQuery || '%')
          AND (:artistName IS NULL OR artist_name = :artistName COLLATE NOCASE)
        ORDER BY id ASC LIMIT :limit
    """
    )
    suspend fun getHistoryCandidatePage(
        startTime: Long,
        endTime: Long,
        afterId: Long,
        maxId: Long,
        searchQuery: String?,
        artistName: String?,
        limit: Int
    ): List<ScrobbleArchive>

    /** Only the fields needed to count decoded plays, in bounded primary-key pages. */
    @Query(
        """
        SELECT id, timestamps_blob FROM scrobbles_archive
        WHERE id > :afterId AND id <= :maxId
          AND first_scrobble <= :endTime AND last_scrobble >= :startTime
        ORDER BY id ASC LIMIT :limit
    """
    )
    suspend fun getTimestampPageInDateRange(
        startTime: Long,
        endTime: Long,
        afterId: Long,
        maxId: Long,
        limit: Int
    ): List<ArchiveTimestampPageRow>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE first_scrobble <= :endTime AND last_scrobble >= :startTime
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun getInDateRange(
        startTime: Long,
        endTime: Long,
        limit: Int = 100
    ): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE artist_name_normalized = :artistNormalized
        AND first_scrobble <= :endTime AND last_scrobble >= :startTime
        ORDER BY play_count DESC
    """
    )
    suspend fun getByArtistInDateRange(
        artistNormalized: String,
        startTime: Long,
        endTime: Long
    ): List<ScrobbleArchive>

    // Paginated Queries (for History Screen)
    @Query(
        """
        SELECT * FROM scrobbles_archive
        WHERE id <= :maxId AND first_scrobble <= :endTime AND last_scrobble >= :startTime
          AND (:beforeTimestamp IS NULL OR last_scrobble < :beforeTimestamp
              OR (last_scrobble = :beforeTimestamp AND id < :beforeId))
          AND (:query IS NULL OR track_title LIKE '%' || :query || '%'
              OR artist_name LIKE '%' || :query || '%'
              OR album_name LIKE '%' || :query || '%')
          AND (:afterTimestamp IS NULL OR first_scrobble < :afterTimestamp
              OR (first_scrobble = :afterTimestamp AND id < :afterId))
        ORDER BY last_scrobble DESC, id DESC LIMIT :limit
    """
    )
    suspend fun getGroupedHistoryCandidates(
        startTime: Long,
        endTime: Long,
        maxId: Long,
        beforeTimestamp: Long?,
        beforeId: Long,
        query: String?,
        limit: Int,
        afterTimestamp: Long? = null,
        afterId: Long = Long.MAX_VALUE
    ): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE 
            (:startTime IS NULL OR last_scrobble >= :startTime) AND
            (:endTime IS NULL OR first_scrobble <= :endTime) AND
            (:searchQuery IS NULL OR :searchQuery = '' OR 
                track_title LIKE '%' || :searchQuery || '%' OR 
                artist_name LIKE '%' || :searchQuery || '%' OR 
                album_name LIKE '%' || :searchQuery || '%')
        ORDER BY last_scrobble DESC
        LIMIT :limit OFFSET :offset
    """
    )
    suspend fun getArchivePaginated(
        searchQuery: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        limit: Int,
        offset: Int
    ): List<ScrobbleArchive>

    // `countArchive` was removed here: it had no callers anywhere in the project, and it was an
    // unbounded SELECT COUNT(*) over three leading-wildcard LIKEs, so it could only ever have been
    // a full scan. Nothing needed it; leaving it would have invited a future caller to reach for
    // the most expensive query in this file.

    // Top Tracks Queries
    @Query(
        """
        SELECT * FROM scrobbles_archive 
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun getTopByPlayCount(limit: Int = 100): List<ScrobbleArchive>

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE artist_name_normalized = :artistNormalized
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun getTopByArtist(artistNormalized: String, limit: Int = 50): List<ScrobbleArchive>

    // Statistics Queries
    @Query(
        """
        SELECT COALESCE(SUM(play_count), 0) FROM scrobbles_archive 
        WHERE first_scrobble <= :endTime AND last_scrobble >= :startTime
    """
    )
    suspend fun getTotalScrobblesInRange(startTime: Long, endTime: Long): Long

    @Query(
        """
        SELECT COUNT(*) FROM scrobbles_archive 
        WHERE first_scrobble <= :endTime AND last_scrobble >= :startTime
    """
    )
    suspend fun getUniqueTracksInRange(startTime: Long, endTime: Long): Int

    @Query("SELECT COUNT(DISTINCT artist_name_normalized) FROM scrobbles_archive")
    suspend fun getUniqueArtistCount(): Int

    @Query("SELECT COALESCE(SUM(LENGTH(timestamps_blob)), 0) FROM scrobbles_archive")
    suspend fun getStorageSizeBytes(): Long

    /**
     * Album name rewrite during album merge.
     */
    @Query(
        """
        UPDATE scrobbles_archive
        SET album_name = :targetAlbumTitle
        WHERE album_name = :sourceAlbumTitle
        AND artist_name_normalized = :artistNameNormalized
    """
    )
    suspend fun updateAlbumName(
        sourceAlbumTitle: String,
        targetAlbumTitle: String,
        artistNameNormalized: String
    ): Int

    // Promotion Operations
    @Query("SELECT EXISTS(SELECT 1 FROM scrobbles_archive WHERE track_hash = :trackHash)")
    suspend fun exists(trackHash: String): Boolean

    @Query(
        """
        SELECT * FROM scrobbles_archive 
        WHERE play_count >= :minPlayCount
        ORDER BY play_count DESC
        LIMIT :limit
    """
    )
    suspend fun getCandidatesForPromotion(
        minPlayCount: Int = 10,
        limit: Int = 50
    ): List<ScrobbleArchive>

    // Batch Operations

    @Transaction
    suspend fun insertAllBatched(archives: List<ScrobbleArchive>): List<Long> {
        val results = mutableListOf<Long>()
        archives.chunked(BATCH_SIZE).forEach { batch ->
            results.addAll(insertAll(batch))
        }
        return results
    }

    /**
     * WARNING: This replaces timestamps entirely. For merging, use upsertWithMerge.
     */
    @Transaction
    suspend fun upsert(archive: ScrobbleArchive): Long {
        val existing = getByTrackHash(archive.trackHash)
        return if (existing != null) {
            update(archive.copy(id = existing.id))
            existing.id
        } else {
            insert(archive)
        }
    }

    /**
     * Merge new timestamps into the existing blob when the track already has an archive row.
     * Needed because the same track can appear in multiple import batches.
     *
     * Returns the archive id and how many of the incoming timestamps were new.
     */
    @Transaction
    suspend fun upsertWithMerge(
        archive: ScrobbleArchive,
        decompressTimestamps: (ByteArray) -> List<Long>,
        compressTimestamps: (List<Long>) -> ByteArray
    ): Pair<Long, Int> {
        val newTimestamps = decompressTimestamps(archive.timestampsBlob)
        check(newTimestamps.isNotEmpty()) { "Incoming archive timestamps are unreadable" }
        val existing = getByTrackHash(archive.trackHash)

        return if (existing != null) {
            // Never replace an unreadable existing history with a readable subset.
            val decoded = decompressTimestamps(existing.timestampsBlob)
            check(decoded.isNotEmpty()) { "Existing archive timestamps are unreadable" }
            val sortedTimestamps = mergeArchiveTimestamps(decoded, newTimestamps)
            val newCount = sortedTimestamps.size - decoded.size
            val summaryCorrect = existing.playCount == decoded.size &&
                existing.firstScrobble == decoded.first() && existing.lastScrobble == decoded.last()
            if (newCount == 0 && summaryCorrect) return Pair(existing.id, 0)

            // Keep unchanged blobs byte-for-byte. Check any new encoding before
            // writing; the versioned codec supports lossless millisecond unions.
            val mergedBlob = if (newCount == 0) {
                existing.timestampsBlob
            } else {
                compressTimestamps(sortedTimestamps).also { blob ->
                    check(decompressTimestamps(blob) == sortedTimestamps) {
                        "Merged archive timestamps cannot be represented without loss"
                    }
                }
            }

            // Update with merged data
            val merged =
                existing.copy(
                    timestampsBlob = mergedBlob,
                    playCount = sortedTimestamps.size,
                    firstScrobble = sortedTimestamps.first(),
                    lastScrobble = sortedTimestamps.last(),
                    updatedAt = System.currentTimeMillis()
                )
            update(merged)

            Pair(existing.id, newCount)
        } else {
            val id = insert(
                archive.copy(
                    playCount = newTimestamps.size,
                    firstScrobble = newTimestamps.first(),
                    lastScrobble = newTimestamps.last()
                )
            )
            Pair(id, newTimestamps.size)
        }
    }

    /**
     * Upsert many archives with timestamp merge inside a single transaction.
     *
     * The import flushes ~500 archives per batch; calling [upsertWithMerge] once
     * per archive costs one transaction (one fsync) each. Wrapping the loop in a
     * single transaction makes the whole batch one fsync.
     *
     * @return Number of archives processed (callers do not use per-archive counts).
     */
    @Transaction
    suspend fun upsertAllWithMerge(
        archives: List<ScrobbleArchive>,
        decompressTimestamps: (ByteArray) -> List<Long>,
        compressTimestamps: (List<Long>) -> ByteArray
    ): Int {
        archives.forEach { archive ->
            upsertWithMerge(archive, decompressTimestamps, compressTimestamps)
        }
        return archives.size
    }
}

/** A lightweight archive projection; no track metadata is materialized during counting. */
data class ArchiveTimestampPageRow(
    val id: Long,
    @ColumnInfo(name = "timestamps_blob") val timestampsBlob: ByteArray
)

/** Lifetime archive totals, independent of import-session metadata. */
data class ArchiveSummary(val tracks: Int, val plays: Long)

/** Only the fields needed to verify and conditionally repair a summary. */
data class ArchiveRepairRow(
    val id: Long,
    @ColumnInfo(name = "timestamps_blob") val timestampsBlob: ByteArray,
    @ColumnInfo(name = "play_count") val playCount: Int,
    @ColumnInfo(name = "first_scrobble") val firstScrobble: Long,
    @ColumnInfo(name = "last_scrobble") val lastScrobble: Long
)
