package me.avinas.tempo.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.AlbumAlias

@Dao
interface AlbumDao {
    @Query("SELECT * FROM albums WHERE id = :id")
    fun getById(id: Long): Flow<Album?>

    // Resolve only artwork. The fallback matches Album Details membership and
    // prefers remote artwork, then the same title order as the track list.
    @Query(
        """
        SELECT (
            SELECT COALESCE(
                CASE WHEN TRIM(a.artwork_url) <> '' THEN a.artwork_url END,
                (
                    SELECT COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, ''))
                    FROM tracks t
                    LEFT JOIN enriched_metadata em ON em.track_id = t.id
                    WHERE t.album = a.title
                      AND (t.primary_artist_id = a.artist_id OR LOWER(t.artist) = LOWER(ar.name))
                      AND TRIM(COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, ''))) <> ''
                    ORDER BY CASE WHEN COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, ''))
                        GLOB 'http*' THEN 0 ELSE 1 END, t.title ASC, t.id ASC
                    LIMIT 1
                )
            )
            FROM albums a
            JOIN artists ar ON ar.id = a.artist_id
            WHERE a.id = :albumId
        ) AS artworkUrl
    """
    )
    fun observeCoverArtwork(albumId: Long): Flow<AlbumCoverArtwork>

    @Query(
        """
        SELECT title, artist_id AS artistId, release_year AS releaseYear, release_type AS releaseType,
               release_year_manually_set AS releaseYearManuallySet, release_type_manually_set AS releaseTypeManuallySet
        FROM albums
        WHERE id = :albumId
    """
    )
    fun observeReleaseMetadata(albumId: Long): Flow<AlbumReleaseMetadata?>

    @Query("SELECT * FROM albums WHERE id = :id")
    suspend fun getAlbumById(id: Long): Album?

    @Query(
        """
        SELECT a.* FROM albums a 
        INNER JOIN artists ar ON a.artist_id = ar.id 
        WHERE a.title = :title AND ar.name = :artistName 
        LIMIT 1
    """
    )
    suspend fun getAlbumByTitleAndArtist(title: String, artistName: String): Album?

    @Query("SELECT * FROM albums WHERE artist_id = :artistId AND title = :title ORDER BY id")
    suspend fun getCanonicalAlbumCandidates(artistId: Long, title: String): List<Album>

    @Query("SELECT * FROM album_aliases WHERE artist_id = :artistId AND original_title = :title")
    suspend fun findAlbumAlias(artistId: Long, title: String): AlbumAlias?

    @Query("SELECT * FROM album_aliases ORDER BY artist_id, original_title")
    suspend fun getAlbumAliases(): List<AlbumAlias>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAlbumAlias(alias: AlbumAlias)

    @Query("UPDATE album_aliases SET target_album_id = :targetId WHERE target_album_id = :sourceId")
    suspend fun repointAlbumAliases(sourceId: Long, targetId: Long)

    /** Exact titles only; direct identities outrank historical aliases.
     * An incompatible known release or ambiguous direct match is not resolved.
     */
    @Transaction
    suspend fun resolveAlbumIdentity(artistId: Long, title: String, releaseId: String?): Album? {
        val direct = getCanonicalAlbumCandidates(artistId, title)
        if (direct.isNotEmpty()) {
            if (releaseId != null) {
                val exact = direct.filter { it.musicbrainzId == releaseId }
                if (exact.isNotEmpty()) return exact.singleOrNull()
            }
            return direct.filter { releaseId == null || it.musicbrainzId == null }.singleOrNull()
        }
        val alias = findAlbumAlias(artistId, title) ?: return null
        val target = getAlbumById(alias.targetAlbumId) ?: return null
        val known = listOfNotNull(alias.originalReleaseId, target.musicbrainzId)
        return target.takeIf { releaseId == null || known.isEmpty() || releaseId in known }
    }

    /** Capture a correction before changing/deleting the canonical row. Never
     * steal another album's historical title. The caller owns the larger edit transaction.
     */
    @Transaction
    suspend fun redirectAlbumAliases(source: Album, targetId: Long) {
        check(getAlbumById(targetId) != null) { "Album alias target no longer exists" }
        check(
            getCanonicalAlbumCandidates(source.artistId, source.title).all {
                it.id == source.id || it.id == targetId
            }
        ) { "Ambiguous original album title" }
        val existing = findAlbumAlias(source.artistId, source.title)
        check(
            existing == null || existing.targetAlbumId == source.id ||
                existing.targetAlbumId == targetId
        ) {
            "Original album title already belongs to a different correction"
        }
        if (source.id != targetId) repointAlbumAliases(source.id, targetId)
        if (existing == null) {
            insertAlbumAlias(
                AlbumAlias(
                    source.artistId,
                    source.title,
                    targetId,
                    source.musicbrainzId
                )
            )
        }
    }

    @Query("SELECT * FROM albums WHERE musicbrainz_id = :mbid LIMIT 1")
    suspend fun getAlbumByMusicBrainzId(mbid: String): Album?

    @Query("SELECT * FROM albums WHERE artist_id = :artistId")
    fun albumsForArtist(artistId: Long): Flow<List<Album>>

    @Query("SELECT * FROM albums WHERE artist_id = :artistId ORDER BY release_year DESC")
    suspend fun getAlbumsForArtistSync(artistId: Long): List<Album>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(album: Album): Long

    @Update
    suspend fun updateWithExplicitMetadata(album: Album)

    /** Ordinary full-row writes cannot overwrite a current manual release choice. */
    @Transaction
    suspend fun update(album: Album) {
        val current = getAlbumById(album.id) ?: return
        updateWithExplicitMetadata(
            album.copy(
                releaseYear = if (current.releaseYearManuallySet) {
                    current.releaseYear
                } else {
                    album.releaseYear
                },
                releaseType = if (current.releaseTypeManuallySet) {
                    current.releaseType
                } else {
                    album.releaseType
                },
                releaseYearManuallySet = current.releaseYearManuallySet,
                releaseTypeManuallySet = current.releaseTypeManuallySet
            )
        )
    }

    @Query(
        "SELECT EXISTS(SELECT 1 FROM albums WHERE artist_id = :artistId AND id != :albumId AND title = :title COLLATE NOCASE)"
    )
    suspend fun hasConflictingTitle(albumId: Long, artistId: Long, title: String): Boolean

    @Query(
        """
        UPDATE albums
        SET release_year = CASE WHEN release_year_manually_set = 1 THEN release_year ELSE COALESCE(release_year, :year) END,
            release_type = CASE WHEN release_type_manually_set = 1 THEN release_type ELSE COALESCE(release_type, :type) END,
            artwork_url = COALESCE(NULLIF(artwork_url, ''), NULLIF(:artwork, ''), artwork_url),
            musicbrainz_id = COALESCE(musicbrainz_id, :releaseId)
        WHERE id = :albumId AND title = :expectedTitle AND artist_id = :expectedArtistId
          AND (musicbrainz_id IS NULL OR musicbrainz_id = :releaseId)
          AND (
              (release_year_manually_set = 0 AND release_year IS NULL AND :year IS NOT NULL)
              OR (release_type_manually_set = 0 AND release_type IS NULL AND :type IS NOT NULL)
              OR (NULLIF(artwork_url, '') IS NULL AND NULLIF(:artwork, '') IS NOT NULL)
              OR musicbrainz_id IS NULL
          )
          AND NOT EXISTS (
              SELECT 1 FROM albums other WHERE other.musicbrainz_id = :releaseId AND other.id != :albumId
          )
    """
    )
    suspend fun fillMissingReleaseMetadata(
        albumId: Long,
        expectedTitle: String,
        expectedArtistId: Long,
        year: Int?,
        type: String?,
        artwork: String?,
        releaseId: String
    ): Int

    @Delete
    suspend fun delete(album: Album)

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query(
        """
        SELECT a.id, a.title, a.artist_id as artistId, ar.name as artistName,
               a.release_year as releaseYear,
               COALESCE(
                   NULLIF(a.artwork_url, ''),
                   (SELECT COALESCE(NULLIF(t.album_art_url, ''), NULLIF(em.album_art_url, ''))
                    FROM tracks t
                    LEFT JOIN enriched_metadata em ON t.id = em.track_id
                    WHERE t.album = a.title AND (t.artist = ar.name OR t.primary_artist_id = a.artist_id)
                      AND (t.album_art_url IS NOT NULL OR em.album_art_url IS NOT NULL)
                    LIMIT 1)
               ) as artworkUrl,
               a.release_type as releaseType
        FROM albums a
        INNER JOIN artists ar ON a.artist_id = ar.id
        WHERE (INSTR(LOWER(a.title), LOWER(:query)) > 0 OR INSTR(LOWER(ar.name), LOWER(:query)) > 0)
        AND (:excludeAlbumId IS NULL OR a.id != :excludeAlbumId)
        ORDER BY a.title ASC
        LIMIT :limit
    """
    )
    suspend fun searchAlbumsWithArtist(
        query: String,
        excludeAlbumId: Long? = null,
        limit: Int = 30
    ): List<AlbumSearchResult>

    @Query(
        """
        SELECT a.id, a.title, a.artist_id as artistId, ar.name as artistName,
               a.release_year as releaseYear,
               COALESCE(
                   NULLIF(a.artwork_url, ''),
                   (SELECT COALESCE(NULLIF(t.album_art_url, ''), NULLIF(em.album_art_url, ''))
                    FROM tracks t
                    LEFT JOIN enriched_metadata em ON t.id = em.track_id
                    WHERE t.album = a.title AND (t.artist = ar.name OR t.primary_artist_id = a.artist_id)
                      AND (t.album_art_url IS NOT NULL OR em.album_art_url IS NOT NULL)
                    LIMIT 1)
               ) as artworkUrl,
               a.release_type as releaseType
        FROM albums a
        INNER JOIN artists ar ON a.artist_id = ar.id
        WHERE a.artist_id = :artistId
        AND (:excludeAlbumId IS NULL OR a.id != :excludeAlbumId)
        ORDER BY a.release_year DESC, a.title ASC
    """
    )
    suspend fun getAlbumsByArtistWithArtist(
        artistId: Long,
        excludeAlbumId: Long? = null
    ): List<AlbumSearchResult>

    @Query("SELECT COUNT(*) FROM albums")
    suspend fun getAlbumCount(): Int

    /**
     * Get count of actual albums (excluding singles).
     * Includes: Album, EP, Compilation, and items with unknown release_type.
     */
    @Query(
        "SELECT COUNT(*) FROM albums WHERE release_type IS NULL OR LOWER(release_type) != 'single'"
    )
    suspend fun getAlbumCountExcludingSingles(): Int

    /**
     * Get albums for an artist excluding singles.
     */
    @Query(
        "SELECT * FROM albums WHERE artist_id = :artistId AND (release_type IS NULL OR LOWER(release_type) != 'single') ORDER BY release_year DESC"
    )
    fun albumsForArtistExcludingSingles(artistId: Long): Flow<List<Album>>

    /**
     * Get all albums for export.
     */
    @Query("SELECT * FROM albums")
    suspend fun getAllSync(): List<Album>

    /**
     * Re-parent all albums from one artist to another.
     * Used during artist merge so the source artist's CASCADE delete
     * does not destroy album rows.
     */
    @Query("UPDATE albums SET artist_id = :targetArtistId WHERE artist_id = :sourceArtistId")
    suspend fun reassignAlbumArtistRows(sourceArtistId: Long, targetArtistId: Long): Int

    @Query("SELECT * FROM album_aliases WHERE artist_id = :artistId ORDER BY original_title")
    suspend fun getScopedAlbumAliases(artistId: Long): List<AlbumAlias>

    @Query("DELETE FROM album_aliases WHERE artist_id = :artistId AND original_title = :title")
    suspend fun deleteScopedAlbumAlias(artistId: Long, title: String)

    @Transaction
    suspend fun reassignArtist(sourceArtistId: Long, targetArtistId: Long): Int {
        if (sourceArtistId == targetArtistId) return 0
        val aliases = getScopedAlbumAliases(sourceArtistId)
        val changed = reassignAlbumArtistRows(sourceArtistId, targetArtistId)
        for (alias in aliases) {
            check(
                getCanonicalAlbumCandidates(targetArtistId, alias.originalTitle).all {
                    it.id == alias.targetAlbumId
                }
            ) { "Artist merge conflicts with an album correction" }
            val existing = findAlbumAlias(targetArtistId, alias.originalTitle)
            check(
                existing == null || (
                    existing.targetAlbumId == alias.targetAlbumId &&
                        (
                            existing.originalReleaseId == null || alias.originalReleaseId == null ||
                                existing.originalReleaseId == alias.originalReleaseId
                            )
                    )
            ) {
                "Artist merge conflicts with an existing album alias"
            }
            if (existing == null) {
                insertAlbumAlias(alias.copy(artistId = targetArtistId))
            } else if (existing.originalReleaseId == null && alias.originalReleaseId != null) {
                deleteScopedAlbumAlias(targetArtistId, alias.originalTitle)
                insertAlbumAlias(alias.copy(artistId = targetArtistId))
            }
            deleteScopedAlbumAlias(sourceArtistId, alias.originalTitle)
        }
        return changed
    }

    @Query("SELECT artwork_url FROM albums WHERE artwork_url LIKE 'file://%'")
    suspend fun getLocalImageUrls(): List<String>
}

/** A missing URL is an observed empty state, distinct from observing nothing yet. */
data class AlbumCoverArtwork(val artworkUrl: String?)

data class AlbumReleaseMetadata(
    val title: String,
    val artistId: Long,
    val releaseYear: Int?,
    val releaseType: String?,
    val releaseYearManuallySet: Boolean = false,
    val releaseTypeManuallySet: Boolean = false
)

data class AlbumSearchResult(
    val id: Long,
    val title: String,
    @ColumnInfo(name = "artistId") val artistId: Long,
    @ColumnInfo(name = "artistName") val artistName: String,
    @ColumnInfo(name = "releaseYear") val releaseYear: Int?,
    @ColumnInfo(name = "artworkUrl") val artworkUrl: String?,
    @ColumnInfo(name = "releaseType") val releaseType: String? = null
)
