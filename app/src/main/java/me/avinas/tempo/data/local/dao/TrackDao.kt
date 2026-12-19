package me.avinas.tempo.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackMetadataPatch

@Dao
interface TrackDao {

    // Basic CRUD Operations

    @Query("SELECT * FROM tracks WHERE id = :id")
    fun getById(id: Long): Flow<Track?>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getTrackById(id: Long): Track?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getTracksByIds(ids: List<Long>): List<Track>

    @Query(
        """
        SELECT t.id AS trackId,
               COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, '')) AS artworkUrl
        FROM tracks t
        LEFT JOIN enriched_metadata em ON em.track_id = t.id
        WHERE t.id IN (:trackIds)
    """
    )
    fun observeArtwork(trackIds: List<Long>): Flow<List<TrackArtworkRow>>

    // A unanimous track cover is valid for any period's subset of the album.
    // A partial or conflicting set must keep the cover from the ranking snapshot.
    @Query(
        """
        WITH track_art AS (
            SELECT t.album, t.artist,
                   COALESCE(NULLIF(em.album_art_url, ''), NULLIF(t.album_art_url, '')) AS artworkUrl
            FROM tracks t
            LEFT JOIN enriched_metadata em ON em.track_id = t.id
            WHERE t.album IN (:titles)
        )
        SELECT album, artist, MAX(artworkUrl) AS artworkUrl
        FROM track_art
        GROUP BY album, artist
        HAVING COUNT(*) > 1 AND (
            COUNT(artworkUrl) = 0
            OR (COUNT(artworkUrl) = COUNT(*) AND MIN(artworkUrl) = MAX(artworkUrl))
        )
    """
    )
    fun observeAlbumArtwork(titles: List<String>): Flow<List<RankedAlbumArtworkRow>>

    @Query("SELECT * FROM tracks WHERE spotify_id = :spotifyId LIMIT 1")
    suspend fun findBySpotifyId(spotifyId: String): Track?

    @Query("SELECT * FROM tracks WHERE youtube_id = :youtubeId LIMIT 1")
    suspend fun findByYoutubeId(youtubeId: String): Track?

    @Query("SELECT * FROM tracks WHERE musicbrainz_id = :musicbrainzId LIMIT 1")
    suspend fun findByMusicBrainzId(musicbrainzId: String): Track?

    @Query("SELECT * FROM tracks WHERE musicbrainz_id = :musicBrainzId ORDER BY id LIMIT 2")
    suspend fun findMusicBrainzIdentityCandidates(musicBrainzId: String): List<Track>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackRow(track: Track): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackRows(tracks: List<Track>): List<Long>

    // Only apply a same-artist correction to denormalized track membership.
    // A cross-artist alias requires a separate artist identity decision.
    // An existing canonical title always wins over an old alias.
    @Query(
        """
        SELECT CASE WHEN COUNT(*) = 1 THEN MAX(a.title) END FROM album_aliases aa
        JOIN albums a ON a.id = aa.target_album_id AND a.artist_id = aa.artist_id
        WHERE aa.original_title = :title
          AND aa.artist_id IN (
            SELECT :artistId WHERE :artistId IS NOT NULL
            UNION ALL
            SELECT id FROM artists WHERE :artistId IS NULL AND name = :artistName
          )
          AND NOT EXISTS (SELECT 1 FROM albums direct
            WHERE direct.artist_id = aa.artist_id AND direct.title = :title)
          AND NOT EXISTS (SELECT 1 FROM albums other
            WHERE other.artist_id = a.artist_id AND other.title = a.title AND other.id != a.id)
          AND (:releaseId IS NULL OR aa.original_release_id = :releaseId
            OR a.musicbrainz_id = :releaseId
            OR (aa.original_release_id IS NULL AND a.musicbrainz_id IS NULL))
    """
    )
    suspend fun correctedAutomaticAlbumTitle(
        artistId: Long?,
        artistName: String,
        title: String,
        releaseId: String? = null
    ): String?

    suspend fun resolveAutomaticAlbum(track: Track): Track {
        val title = track.album ?: return track
        if (track.albumManuallySet || title.isBlank()) return track
        val corrected =
            correctedAutomaticAlbumTitle(track.primaryArtistId, track.artist, title) ?: return track
        return track.copy(album = corrected)
    }

    @Transaction
    suspend fun insert(track: Track): Long = insertTrackRow(resolveAutomaticAlbum(track))

    @Transaction
    suspend fun insertAll(tracks: List<Track>): List<Long> {
        // Cache by scope and historical title within this batch; no persistent
        // cache can go stale after a concurrent user correction.
        val titles = HashMap<Triple<Long?, String, String>, String?>()
        return insertTrackRows(
            tracks.map { track ->
                val title = track.album
                if (track.albumManuallySet || title.isNullOrBlank()) {
                    track
                } else {
                    val key = Triple(track.primaryArtistId, track.artist, title)
                    if (!titles.containsKey(key)) {
                        titles[key] =
                            correctedAutomaticAlbumTitle(key.first, key.second, key.third)
                    }
                    track.copy(album = titles[key] ?: title)
                }
            }
        )
    }

    @Update
    suspend fun updateRowUnchecked(track: Track)

    /** Automatic full-row writes cannot change a manual album or duration decision. */
    @Transaction
    suspend fun update(track: Track) {
        val current = getTrackById(track.id) ?: return
        updateRowUnchecked(
            resolveAutomaticAlbum(
                track.copy(
                    album = if (current.albumManuallySet) current.album else track.album,
                    albumManuallySet = current.albumManuallySet,
                    duration = if (current.durationManuallySet) {
                        current.duration
                    } else {
                        track.duration
                    },
                    durationManuallySet = current.durationManuallySet
                )
            )
        )
    }

    /**
     * Identity backfill is based on the current row inside the write transaction,
     * never a stale Track returned by an earlier lookup. A conflicting provider
     * ID (including an ID owned by a different row) fails atomically rather than
     * merging two recordings or returning metadata that was not persisted.
     */
    @Transaction
    suspend fun backfillMissingMetadata(trackId: Long, patch: TrackMetadataPatch): Track {
        val current = checkNotNull(getTrackById(trackId)) { "Resolved track no longer exists" }
        val updated = resolveAutomaticAlbum(patch.applyTo(current))
        if (updated != current) {
            check(
                updateIdentityAndMissingMetadata(
                    trackId,
                    updated.spotifyId,
                    updated.musicbrainzId,
                    updated.youtubeId,
                    updated.album,
                    updated.duration
                ) == 1
            ) { "Resolved track disappeared during metadata backfill" }
        }
        return updated
    }

    @Query(
        """
        UPDATE tracks SET spotify_id = :spotifyId, musicbrainz_id = :musicbrainzId,
            youtube_id = :youtubeId,
            album = CASE WHEN album_manually_set = 1 THEN album ELSE :album END,
            duration = CASE WHEN duration_manually_set = 1 THEN duration ELSE :duration END
        WHERE id = :trackId
    """
    )
    suspend fun updateIdentityAndMissingMetadata(
        trackId: Long,
        spotifyId: String?,
        musicbrainzId: String?,
        youtubeId: String?,
        album: String?,
        duration: Long?
    ): Int

    /**
     * Full-row Track updates are used for artist, album, duration and identifier
     * maintenance. Artwork is deliberately NOT part of that contract: preserving
     * the currently stored URL prevents a stale Track snapshot from resurrecting an
     * old cover after the user changed or reset it.
     */
    @Query(
        """
        SELECT album_art_url FROM enriched_metadata
        WHERE track_id = :trackId
        AND album_art_source = 'USER_SELECTED'
        AND album_art_url IS NOT NULL
        AND album_art_url != ''
        LIMIT 1
    """
    )
    suspend fun getManualAlbumArtUrl(trackId: Long): String?

    @Query("SELECT album_art_source FROM enriched_metadata WHERE track_id = :trackId LIMIT 1")
    suspend fun getAlbumArtSource(trackId: Long): AlbumArtSource?

    @Query("SELECT album_art_url FROM enriched_metadata WHERE track_id = :trackId LIMIT 1")
    suspend fun getMetadataAlbumArtUrl(trackId: Long): String?

    @Query("SELECT album_art_url FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun getCurrentTrackAlbumArtUrl(trackId: Long): String?

    @Transaction
    suspend fun updatePreservingManualArtwork(track: Track) {
        val source = getAlbumArtSource(track.id)
        val manualArt = if (source == AlbumArtSource.USER_SELECTED) {
            getManualAlbumArtUrl(track.id)
        } else {
            null
        }
        val currentTrackArt = getCurrentTrackAlbumArtUrl(track.id)
        val preservedArtwork = resolveProtectedTrackArtwork(
            source = source,
            manualArtUrl = manualArt,
            currentTrackArtUrl = currentTrackArt,
            incomingArtUrl = currentTrackArt
        )
        update(track.copy(albumArtUrl = preservedArtwork))
    }

    /**
     * The only automatic path allowed to change Track.album_art_url.
     *
     * Re-check the authoritative metadata decision in the same transaction. Once
     * enriched_metadata contains an accepted automatic cover, callers with stale
     * provider results must mirror that canonical URL instead of diverging the
     * Track row. USER_SELECTED and USER_RESET retain their stronger protections.
     */
    @Transaction
    suspend fun updateAutomaticAlbumArtUrl(trackId: Long, albumArtUrl: String?): String? {
        val source = getAlbumArtSource(trackId)
        val manualArt = if (source == AlbumArtSource.USER_SELECTED) {
            getManualAlbumArtUrl(trackId)
        } else {
            null
        }
        val canonicalAutomaticArt =
            if (source != null &&
                source != AlbumArtSource.NONE &&
                source != AlbumArtSource.USER_RESET &&
                source != AlbumArtSource.USER_SELECTED
            ) {
                getMetadataAlbumArtUrl(trackId)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        val currentTrackArt = getCurrentTrackAlbumArtUrl(trackId)
        val resolvedArtwork = resolveAutomaticTrackArtwork(
            source = source,
            manualArtUrl = manualArt,
            currentTrackArtUrl = currentTrackArt,
            canonicalAutomaticArtUrl = canonicalAutomaticArt,
            incomingArtUrl = albumArtUrl
        )

        updateAlbumArtUrl(
            trackId = trackId,
            albumArtUrl = resolvedArtwork
        )
        return resolvedArtwork
    }

    /**
     * Targeted update avoids overwriting other columns (e.g. enriched art URLs).
     *
     * @return rows rewritten. A silent 0 means the track row no longer exists, which
     * callers must surface instead of reporting a rename that never landed.
     */
    @Query("UPDATE tracks SET title = :title WHERE id = :trackId")
    suspend fun updateTitle(trackId: Long, title: String): Int

    /** Reject a stale editor or an identity already owned by another recording. */
    @Query(
        """
        UPDATE tracks SET title = :newTitle
        WHERE id = :trackId AND title = :expectedTitle AND artist = :expectedArtist
          AND NOT EXISTS (
              SELECT 1 FROM tracks other WHERE other.id != :trackId
              AND other.artist = :expectedArtist COLLATE NOCASE
              AND other.title COLLATE NOCASE IN (:newTitle, :expectedTitle)
          )
          AND NOT EXISTS (
              SELECT 1 FROM track_aliases a WHERE a.target_track_id != :trackId
              AND a.original_artist = :expectedArtist COLLATE NOCASE
              AND a.original_title COLLATE NOCASE IN (:newTitle, :expectedTitle)
          )
    """
    )
    suspend fun renameUnambiguousTrack(
        trackId: Long,
        expectedTitle: String,
        expectedArtist: String,
        newTitle: String
    ): Int

    /** Update only content classification without overwriting concurrently refreshed metadata. */
    @Query("UPDATE tracks SET content_type = :contentType WHERE id = :trackId")
    suspend fun updateContentType(trackId: Long, contentType: String): Int

    /** Update only the artwork URL without overwriting concurrently refreshed track metadata. */
    @Query("UPDATE tracks SET album_art_url = :albumArtUrl WHERE id = :trackId")
    suspend fun updateAlbumArtUrl(trackId: Long, albumArtUrl: String?)

    @Query(
        """
        UPDATE tracks
        SET album_art_url = :replacementUrl
        WHERE id = :trackId
        AND album_art_url = :expectedLocalUrl
        AND (album_art_url LIKE 'file://%' OR album_art_url LIKE 'content://%')
    """
    )
    suspend fun replaceLocalAlbumArtUrlIfMatches(
        trackId: Long,
        expectedLocalUrl: String,
        replacementUrl: String
    ): Int

    /**
     * Promote a consumed local fallback back to the authoritative remote artwork.
     *
     * The replacement is allowed only while automatic metadata still owns a real
     * remote/API cover and Track still points at the exact local fallback that the
     * UI just consumed.
     */
    @Transaction
    suspend fun promoteLocalAlbumArtToCanonicalIfMatches(
        trackId: Long,
        expectedLocalUrl: String
    ): String? {
        val source = getAlbumArtSource(trackId)
        if (source?.isApiSource() != true) return null

        val canonicalRemote =
            getMetadataAlbumArtUrl(trackId)
                ?.takeIf { isRemoteArtwork(it) }
                ?: return null

        val updated =
            replaceLocalAlbumArtUrlIfMatches(
                trackId = trackId,
                expectedLocalUrl = expectedLocalUrl,
                replacementUrl = canonicalRemote
            )

        return canonicalRemote.takeIf { updated > 0 }
    }

    @Query(
        "UPDATE tracks SET youtube_id = :youtubeId WHERE id = :trackId AND (youtube_id IS NULL OR youtube_id = '')"
    )
    suspend fun updateYoutubeIdIfMissing(trackId: Long, youtubeId: String): Int

    @Query(
        """
        UPDATE tracks
        SET musicbrainz_id = :recordingId, album = CASE
            WHEN album_manually_set = 0 AND album IS :expectedAlbum AND (album IS NULL OR album = '') THEN :albumTitle
            ELSE album END
        WHERE id = :trackId
    """
    )
    suspend fun saveMusicBrainzRecordingRow(
        trackId: Long,
        recordingId: String,
        albumTitle: String?,
        expectedAlbum: String?
    )

    @Transaction
    suspend fun saveMusicBrainzRecording(
        trackId: Long,
        recordingId: String,
        albumTitle: String?,
        expectedAlbum: String?,
        releaseId: String? = null
    ) {
        val track = getTrackById(trackId) ?: return
        val corrected = albumTitle?.let {
            correctedAutomaticAlbumTitle(track.primaryArtistId, track.artist, it, releaseId)
        } ?: albumTitle
        saveMusicBrainzRecordingRow(trackId, recordingId, corrected, expectedAlbum)
    }

    /** Explicit edit: value and provenance change atomically, without editing listening events. */
    @Query(
        "UPDATE tracks SET duration = :duration, duration_manually_set = :locked WHERE id = :trackId"
    )
    suspend fun setDurationOverride(trackId: Long, duration: Long?, locked: Boolean): Int

    // ponytail: album membership is denormalized via the `album` string column, matched
    // against (album title, artist name) in StatsDao. Null = not on any album.
    @Query("UPDATE tracks SET album = :albumTitle, album_manually_set = 1 WHERE id = :trackId")
    suspend fun setTrackAlbum(trackId: Long, albumTitle: String?)

    @Query(
        """
        UPDATE tracks SET album = (
            SELECT title FROM albums WHERE id = :albumId
        ), album_manually_set = 1
        WHERE id = :trackId AND EXISTS (
            SELECT 1 FROM albums a JOIN artists ar ON ar.id = a.artist_id
            WHERE a.id = :albumId
              AND (tracks.primary_artist_id = ar.id OR LOWER(tracks.artist) = LOWER(ar.name))
              AND NOT EXISTS (
                  SELECT 1 FROM albums other WHERE other.id != a.id
                  AND other.artist_id = a.artist_id AND other.title = a.title COLLATE NOCASE
              )
        )
    """
    )
    suspend fun assignTrackToAlbum(trackId: Long, albumId: Long): Int

    @Query(
        """
        UPDATE tracks SET album = NULL, album_manually_set = 1
        WHERE id = :trackId AND EXISTS (
            SELECT 1 FROM albums a JOIN artists ar ON ar.id = a.artist_id
            WHERE a.id = :albumId AND tracks.album = a.title
              AND (tracks.primary_artist_id = ar.id OR LOWER(tracks.artist) = LOWER(ar.name))
              AND NOT EXISTS (
                  SELECT 1 FROM albums other WHERE other.id != a.id
                  AND other.artist_id = a.artist_id AND other.title = a.title COLLATE NOCASE
              )
        )
    """
    )
    suspend fun removeTrackFromAlbum(trackId: Long, albumId: Long): Int

    /**
     * Commit the manual decision and mirror an unambiguous compressed identity
     * together. Ambiguous or legacy unmatched archive rows are left untouched.
     */
    @Transaction
    suspend fun changeAlbumMembership(trackId: Long, albumId: Long, remove: Boolean): Int {
        val changed = if (remove) {
            removeTrackFromAlbum(trackId, albumId)
        } else {
            assignTrackToAlbum(trackId, albumId)
        }
        if (changed == 1) {
            val track = checkNotNull(getTrackById(trackId))
            mirrorManualAlbumToArchive(
                track.id,
                ScrobbleArchive.generateTrackHash(track.artist, track.title),
                System.currentTimeMillis()
            )
        }
        return changed
    }

    /** Only display metadata changes; the archive's timestamps and counts are never rewritten. */
    @Query(
        """
        UPDATE scrobbles_archive
        SET album_name = (SELECT album FROM tracks WHERE id = :trackId), updated_at = :now
        WHERE track_hash = :trackHash AND EXISTS (
            SELECT 1 FROM tracks t WHERE t.id = :trackId AND t.album_manually_set = 1
              AND t.title = scrobbles_archive.track_title COLLATE NOCASE
              AND t.artist = scrobbles_archive.artist_name COLLATE NOCASE
              AND (t.musicbrainz_id IS NULL OR t.musicbrainz_id = ''
                OR scrobbles_archive.musicbrainz_id IS NULL OR scrobbles_archive.musicbrainz_id = ''
                OR t.musicbrainz_id = scrobbles_archive.musicbrainz_id)
              AND scrobbles_archive.album_name IS NOT t.album
              AND NOT EXISTS (
                  SELECT 1 FROM tracks other WHERE other.id != t.id
                    AND other.title = t.title COLLATE NOCASE AND other.artist = t.artist COLLATE NOCASE
              )
              AND NOT EXISTS (
                  SELECT 1 FROM track_aliases a WHERE a.target_track_id != t.id
                    AND a.original_title = t.title COLLATE NOCASE AND a.original_artist = t.artist COLLATE NOCASE
              )
        )
    """
    )
    suspend fun mirrorManualAlbumToArchive(trackId: Long, trackHash: String, now: Long): Int

    /** Read only archive identities that are not governed by an explicit track choice. */
    @Query(
        """
        SELECT sa.track_hash AS trackHash, sa.artist_name AS artistName, sa.album_name AS albumTitle
        FROM scrobbles_archive sa
        WHERE sa.track_hash IN (:hashes) AND sa.album_name IS NOT NULL AND sa.album_name != ''
          AND NOT EXISTS (
              SELECT 1 FROM tracks t WHERE t.album_manually_set = 1
                AND t.title = sa.track_title COLLATE NOCASE AND t.artist = sa.artist_name COLLATE NOCASE
          )
    """
    )
    suspend fun getAutomaticArchiveAlbumIdentities(
        hashes: List<String>
    ): List<AutomaticArchiveAlbumIdentity>

    @Query(
        """
        UPDATE scrobbles_archive SET album_name = :correctedTitle, updated_at = :now
        WHERE track_hash = :hash AND album_name = :originalTitle
    """
    )
    suspend fun applyArchiveAlbumCorrection(
        hash: String,
        originalTitle: String,
        correctedTitle: String,
        now: Long
    ): Int

    /** Fetch only manual identities relevant to a bounded import page. */
    @Query(
        """
        SELECT id, title, artist FROM tracks
        WHERE album_manually_set = 1 AND title COLLATE NOCASE IN (:titles)
    """
    )
    suspend fun getManualAlbumArchiveIdentities(
        titles: List<String>
    ): List<ManualAlbumArchiveIdentity>

    /** Resume automatic gap-fill without deleting the currently assigned album. */
    @Query(
        "UPDATE tracks SET album_manually_set = 0 WHERE id = :trackId AND album_manually_set = 1"
    )
    suspend fun resetManualAlbumMembership(trackId: Long): Int

    // ponytail: match on primary_artist_id (feat. tracks keep the main artist as
    // primary) with exact-string fallback for legacy unlinked tracks.
    @Query(
        """
        SELECT * FROM tracks
        WHERE (primary_artist_id = :artistId OR LOWER(artist) = LOWER(:artistName))
        AND (album IS NULL OR album != :albumTitle)
        AND (:query = '' OR INSTR(LOWER(title), LOWER(:query)) > 0)
        ORDER BY title ASC, id ASC
        LIMIT 100
    """
    )
    suspend fun getCandidateTracksForAlbum(
        artistName: String,
        albumTitle: String,
        query: String,
        artistId: Long
    ): List<Track>

    @Query(
        """
        SELECT * FROM tracks
        WHERE album = :albumTitle
        AND (
            primary_artist_id = :artistId
            OR LOWER(artist) = LOWER(:artistName)
        )
        ORDER BY title ASC
    """
    )
    suspend fun getTracksForAlbumByArtist(
        albumTitle: String,
        artistId: Long,
        artistName: String
    ): List<Track>

    @Query(
        """
        UPDATE tracks
        SET album = :targetAlbumTitle, album_manually_set = 1
        WHERE album = :sourceAlbumTitle
        AND (
            primary_artist_id = :artistId
            OR LOWER(artist) = LOWER(:artistName)
        )
    """
    )
    suspend fun reassignAlbumTracks(
        sourceAlbumTitle: String,
        targetAlbumTitle: String,
        artistId: Long,
        artistName: String
    ): Int

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM manual_content_marks WHERE target_track_id = :trackId")
    suspend fun deleteTrackContentMarks(trackId: Long)

    /** Explicit full deletion only. Other track-removal paths retain durable content rules. */
    @Transaction
    suspend fun deleteTrackWithAllData(trackId: Long): Int {
        if (getTrackById(trackId) == null) return 0
        // Marks deliberately have no FK. All other children (including listening
        // observations and track-artist links) cascade with the parent deletion.
        deleteTrackContentMarks(trackId)
        val deleted = deleteById(trackId)
        check(deleted == 1) { "Track disappeared during deletion" }
        return deleted
    }

    @Query("SELECT * FROM tracks ORDER BY title ASC")
    fun all(): Flow<List<Track>>

    @Query("SELECT * FROM tracks ORDER BY title ASC")
    suspend fun getAllSync(): List<Track>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun getCount(): Int

    @Query("SELECT album_art_url FROM tracks WHERE album_art_url LIKE 'file://%'")
    suspend fun getLocalImageUrls(): List<String>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM tracks WHERE album_art_url = :albumArtUrl) +
            (SELECT COUNT(*) FROM albums WHERE artwork_url = :albumArtUrl) +
            (SELECT COUNT(*) FROM artists WHERE image_url = :albumArtUrl)
    """
    )
    suspend fun countAlbumArtUrlReferences(albumArtUrl: String): Int

    // Find by Title and Artist

    /**
     * Find track by exact title and artist match (case-insensitive).
     *
     * Both `COLLATE NOCASE` arms are deliberate: dropping them would change matching semantics
     * and start creating duplicate tracks for case-only differences.
     *
     * DatabaseModule creates the optional composite NOCASE title/artist index on open for both
     * fresh and upgraded installations. The query remains correct without it.
     */
    @Query(
        """
        SELECT * FROM tracks 
        WHERE title = :title COLLATE NOCASE
        AND artist = :artist COLLATE NOCASE
        ORDER BY id ASC
        LIMIT 1
    """
    )
    suspend fun findByTitleAndArtist(title: String, artist: String): Track?

    @Query(
        """
        SELECT * FROM tracks WHERE title = :title COLLATE NOCASE
          AND artist = :artist COLLATE NOCASE ORDER BY id ASC LIMIT 2
    """
    )
    suspend fun findExactIdentityCandidates(title: String, artist: String): List<Track>

    /**
     * Find track by title with fuzzy artist match.
     * Uses INSTR instead of LIKE to avoid SQL wildcard matching on '%' or '_'.
     */
    @Query(
        """
        SELECT * FROM tracks 
        WHERE title = :title COLLATE NOCASE
        AND (
            artist = :artist COLLATE NOCASE
            OR INSTR(LOWER(artist), LOWER(:artist)) > 0
            OR INSTR(LOWER(:artist), LOWER(artist)) > 0
        )
        ORDER BY id ASC
        LIMIT 1
    """
    )
    suspend fun findByTitleAndArtistFuzzy(title: String, artist: String): Track?

    /**
     * Any-artist intersection matching when the strict/fuzzy queries miss. Unlike the
     * partial-match queries below, this one is not capped.
     */
    @Query("SELECT * FROM tracks WHERE title = :title COLLATE NOCASE ORDER BY id ASC")
    suspend fun findCandidatesByTitle(title: String): List<Track>

    /**
     * Fuzzy artist match without loading the whole table. `INSTR` keeps `%` and `_`
     * in names literal (no wildcard surprises).
     */
    @Query(
        """
        SELECT * FROM tracks 
        WHERE INSTR(LOWER(artist), LOWER(:artist)) > 0
        OR INSTR(LOWER(:artist), LOWER(artist)) > 0
        LIMIT 200
    """
    )
    suspend fun findCandidatesByArtist(artist: String): List<Track>

    /**
     * Fuzzy title or artist match, same `INSTR` reasoning as [findCandidatesByArtist].
     */
    @Query(
        """
        SELECT * FROM tracks 
        WHERE INSTR(LOWER(title), LOWER(:title)) > 0
        OR INSTR(LOWER(artist), LOWER(:artist)) > 0
        LIMIT 200
    """
    )
    suspend fun findFuzzyCandidates(title: String, artist: String): List<Track>

    // Queries by Artist ID

    @Query("SELECT * FROM tracks WHERE primary_artist_id = :artistId ORDER BY title ASC")
    suspend fun getTracksByPrimaryArtist(artistId: Long): List<Track>

    @Query("SELECT * FROM tracks WHERE primary_artist_id = :artistId ORDER BY title ASC")
    fun observeTracksByPrimaryArtist(artistId: Long): Flow<List<Track>>

    @Query("SELECT COUNT(*) FROM tracks WHERE primary_artist_id = :artistId")
    suspend fun getTrackCountByPrimaryArtist(artistId: Long): Int

    // Queries for Linking

    @Query(
        "SELECT id FROM tracks WHERE primary_artist_id IS NULL AND id > :afterId " +
            "AND TRIM(artist) != '' ORDER BY id LIMIT :limit"
    )
    suspend fun getUnlinkedArtistTrackIds(afterId: Long, limit: Int): List<Long>

    @Query("UPDATE tracks SET primary_artist_id = :artistId WHERE id = :trackId")
    suspend fun updatePrimaryArtistId(trackId: Long, artistId: Long?)

    @Query(
        """
        SELECT a.* FROM artists a
        INNER JOIN tracks t ON t.primary_artist_id = a.id
        WHERE t.id = :trackId
    """
    )
    suspend fun getPrimaryArtistForTrack(trackId: Long): Artist?

    // Search Operations

    /**
     * Search tracks by title.
     * Limited to 50 results to prevent memory issues with large libraries.
     * INSTR keeps '%'/'_' in the query literal (no wildcard surprises).
     */
    @Query(
        """
        WITH matches AS (
            SELECT id FROM tracks
            WHERE INSTR(LOWER(title), LOWER(:query)) > 0
            ORDER BY title ASC, id ASC
            LIMIT 50
        )
        SELECT t.id, t.title, t.artist, t.album, t.duration,
               COALESCE(
                   NULLIF(t.album_art_url, ''),
                   NULLIF(em.album_art_url, ''),
                   (SELECT a.artwork_url FROM albums a WHERE a.title = t.album LIMIT 1)
               ) as album_art_url,
               t.spotify_id, t.youtube_id, t.musicbrainz_id, t.primary_artist_id, t.content_type, t.album_manually_set, t.duration_manually_set
        FROM matches m
        INNER JOIN tracks t ON t.id = m.id
        LEFT JOIN enriched_metadata em ON t.id = em.track_id
        ORDER BY t.title ASC, t.id ASC
    """
    )
    suspend fun searchByTitle(query: String): List<Track>

    /**
     * Search tracks by artist name.
     * Limited to 50 results to prevent memory issues with large libraries.
     * INSTR keeps '%'/'_' in the query literal (no wildcard surprises).
     */
    @Query(
        """
        WITH matches AS (
            SELECT id FROM tracks
            WHERE INSTR(LOWER(artist), LOWER(:query)) > 0
            ORDER BY title ASC, id ASC
            LIMIT 50
        )
        SELECT t.id, t.title, t.artist, t.album, t.duration,
               COALESCE(
                   NULLIF(t.album_art_url, ''),
                   NULLIF(em.album_art_url, ''),
                   (SELECT a.artwork_url FROM albums a WHERE a.title = t.album LIMIT 1)
               ) as album_art_url,
               t.spotify_id, t.youtube_id, t.musicbrainz_id, t.primary_artist_id, t.content_type, t.album_manually_set, t.duration_manually_set
        FROM matches m
        INNER JOIN tracks t ON t.id = m.id
        LEFT JOIN enriched_metadata em ON t.id = em.track_id
        ORDER BY t.title ASC, t.id ASC
    """
    )
    suspend fun searchByArtist(query: String): List<Track>

    /**
     * Preserve the two independent 50-result caps and title-first ordering of
     * library search, while fetching each matching track's artwork only once.
     * Group the bounded candidate sets, not the entire library.
     */
    @Query(
        """
        WITH title_matches AS (
            SELECT id FROM tracks
            WHERE INSTR(LOWER(title), LOWER(:query)) > 0
            ORDER BY title ASC, id ASC
            LIMIT 50
        ), artist_matches AS (
            SELECT id FROM tracks
            WHERE INSTR(LOWER(artist), LOWER(:query)) > 0
            ORDER BY title ASC, id ASC
            LIMIT 50
        ), matches AS (
            SELECT id, MIN(priority) AS priority FROM (
                SELECT id, 0 AS priority FROM title_matches
                UNION ALL
                SELECT id, 1 AS priority FROM artist_matches
            )
            GROUP BY id
        )
        SELECT t.id, t.title, t.artist, t.album, t.duration,
               COALESCE(
                   NULLIF(t.album_art_url, ''),
                   NULLIF(em.album_art_url, ''),
                   (SELECT a.artwork_url FROM albums a WHERE a.title = t.album LIMIT 1)
               ) as album_art_url,
               t.spotify_id, t.youtube_id, t.musicbrainz_id, t.primary_artist_id, t.content_type, t.album_manually_set, t.duration_manually_set
        FROM matches m
        INNER JOIN tracks t ON t.id = m.id
        LEFT JOIN enriched_metadata em ON t.id = em.track_id
        ORDER BY m.priority ASC, t.title ASC, t.id ASC
    """
    )
    suspend fun searchByTitleOrArtist(query: String): List<Track>

    // Content Type Operations

    /**
     * Update content type for all tracks from a specific artist.
     * Used when user marks an entire artist as podcast/audiobook.
     */
    @Query("UPDATE tracks SET content_type = :contentType WHERE LOWER(artist) = LOWER(:artistName)")
    suspend fun updateContentTypeByArtist(artistName: String, contentType: String): Int

    /**
     * Get all track IDs for a specific artist.
     * Used when deleting all content from an artist.
     */
    @Query("SELECT id FROM tracks WHERE LOWER(artist) = LOWER(:artistName)")
    suspend fun getTrackIdsByArtist(artistName: String): List<Long>

    /**
     * Delete all tracks from a specific artist.
     * Returns the number of deleted rows.
     */
    @Query("DELETE FROM tracks WHERE LOWER(artist) = LOWER(:artistName)")
    suspend fun deleteByArtist(artistName: String): Int

    // Artist Merge Operations

    /**
     * Replace old artist name with new artist name in the artist column.
     * Used during artist merge to update the raw artist string.
     * Handles exact matches only.
     */
    @Query("UPDATE tracks SET artist = :newArtistName WHERE LOWER(artist) = LOWER(:oldArtistName)")
    suspend fun replaceArtistName(oldArtistName: String, newArtistName: String): Int

    /**
     * Tracks whose artist string contains the given name anywhere
     * (case-insensitive). Uses INSTR instead of LIKE so names containing
     * '%' or '_' are matched literally, not as wildcards. Used during
     * artist merge to find multi-artist strings needing segment
     * replacement; the actual replacement happens in Kotlin.
     */
    @Query("SELECT * FROM tracks WHERE INSTR(LOWER(artist), LOWER(:name)) > 0")
    suspend fun getTracksContainingArtistName(name: String): List<Track>

    /**
     * Update the raw artist string of a single track.
     * Used during artist merge after Kotlin-side segment replacement.
     */
    @Query("UPDATE tracks SET artist = :artist WHERE id = :trackId")
    suspend fun updateArtistString(trackId: Long, artist: String): Int
}

internal fun resolveProtectedTrackArtwork(
    source: AlbumArtSource?,
    manualArtUrl: String?,
    currentTrackArtUrl: String?,
    incomingArtUrl: String?
): String? = when (source) {
    AlbumArtSource.USER_SELECTED -> manualArtUrl ?: currentTrackArtUrl ?: incomingArtUrl
    AlbumArtSource.USER_RESET -> null
    else -> incomingArtUrl
}

/**
 * Resolve a Track-table artwork write produced by automatic tracking/enrichment.
 *
 * When enriched_metadata already owns a canonical automatic remote cover,
 * Track.album_art_url may intentionally contain a file:// image as an offline
 * fallback. Keep (or refresh) that local backup instead of replacing it with the
 * remote URL. Remote/stale provider writes still collapse to the canonical
 * metadata URL, while USER_SELECTED and USER_RESET remain authoritative.
 */
internal fun resolveAutomaticTrackArtwork(
    source: AlbumArtSource?,
    manualArtUrl: String?,
    currentTrackArtUrl: String?,
    canonicalAutomaticArtUrl: String?,
    incomingArtUrl: String?
): String? {
    val hasCanonicalRemoteArtwork =
        source?.isApiSource() == true &&
            isRemoteArtwork(canonicalAutomaticArtUrl)

    val automaticCandidate =
        if (hasCanonicalRemoteArtwork) {
            incomingArtUrl?.takeIf(::isLocalBackupArtwork)
                ?: currentTrackArtUrl?.takeIf(::isLocalBackupArtwork)
                ?: canonicalAutomaticArtUrl
        } else {
            incomingArtUrl
        }

    return resolveProtectedTrackArtwork(
        source = source,
        manualArtUrl = manualArtUrl,
        currentTrackArtUrl = currentTrackArtUrl,
        incomingArtUrl = automaticCandidate
    )
}

internal fun isLocalBackupArtwork(url: String?): Boolean = url?.startsWith("file://") == true ||
    url?.startsWith("content://") == true

internal fun isManagedLocalArtworkFile(url: String?): Boolean = url?.startsWith("file://") == true

/**
 * Resolve a `file://` artwork URL to the file it names, but only when that file
 * really lives inside Tempo's own artwork directory.
 *
 * [isManagedLocalArtworkFile] checks the scheme alone, which is not enough to
 * authorise a write or a delete: MediaSession metadata comes from whichever app
 * is playing audio, so `file:///data/data/<pkg>/databases/tempo.db` is a legal
 * input there. Both the candidate and the root are canonicalised first, so `..`
 * segments and symlinks cannot escape either.
 *
 * @param managedRoot directory that holds Tempo-managed artwork
 *   (`filesDir/album_art`). Missing directories are fine — this only decides
 *   whether a path is *allowed*, never whether it exists.
 * @return the canonical file, or null when the URL is not a `file://` URI, names
 *   nothing, or resolves outside [managedRoot].
 */
internal fun managedArtworkFileOrNull(url: String?, managedRoot: File): File? {
    if (!isManagedLocalArtworkFile(url)) return null

    // Formats produced by Tempo are "file://" + an absolute path, giving a third
    // slash ("file:///data/..."). Anything without a rooted path is rejected
    // rather than resolved against the working directory.
    val rawPath = url!!.removePrefix("file://")
    if (rawPath.isEmpty() || !rawPath.startsWith("/")) return null

    val canonicalFile = try {
        File(rawPath).canonicalFile
    } catch (e: IOException) {
        return null
    }
    val canonicalRoot = try {
        managedRoot.canonicalFile
    } catch (e: IOException) {
        return null
    }

    // Require the separator so a sibling such as "album_art_backup" cannot pass a
    // plain prefix comparison, and so the directory itself is never treated as a
    // managed artwork file.
    return canonicalFile.takeIf { it.path.startsWith(canonicalRoot.path + File.separator) }
}

internal fun isRemoteArtwork(url: String?): Boolean =
    url?.startsWith("https://", ignoreCase = true) == true ||
        url?.startsWith("http://", ignoreCase = true) == true

internal fun shouldPreserveLocalTrackBackup(
    source: AlbumArtSource,
    canonicalArtworkUrl: String?,
    currentTrackArtworkUrl: String?
): Boolean = source.isApiSource() &&
    isRemoteArtwork(canonicalArtworkUrl) &&
    isLocalBackupArtwork(currentTrackArtworkUrl)

data class TrackArtworkRow(val trackId: Long, val artworkUrl: String?)

data class RankedAlbumArtworkRow(val album: String, val artist: String, val artworkUrl: String?)

data class ManualAlbumArchiveIdentity(val id: Long, val title: String, val artist: String)
data class AutomaticArchiveAlbumIdentity(
    val trackHash: String,
    val artistName: String,
    val albumTitle: String
)
