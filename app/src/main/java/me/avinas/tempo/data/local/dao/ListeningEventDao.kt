package me.avinas.tempo.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.EventFingerprint
import me.avinas.tempo.data.local.ListeningEventReconciliation
import me.avinas.tempo.data.local.ListeningImportPolicy
import me.avinas.tempo.data.local.ReconciliationTrackScope
import me.avinas.tempo.data.local.SourceAuthority
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ListeningObservation

@Dao
interface ListeningEventDao {
    companion object {
        // SQLite variable limit is 999, ListeningEvent has ~12 columns
        const val BATCH_SIZE = 80

        const val DUPLICATE_TOLERANCE_MS = ListeningImportPolicy.SAME_SOURCE_TOLERANCE_MS
    }

    // Evidence belongs to counted rows; cascading deletes remove it automatically.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertObservations(observations: List<ListeningObservation>)

    @Query(
        "SELECT * FROM listening_observations WHERE track_id = :trackId ORDER BY event_id, observation_key LIMIT :limit"
    )
    suspend fun getObservationTrackPage(trackId: Long, limit: Int): List<ListeningObservation>

    @Delete
    suspend fun deleteObservations(rows: List<ListeningObservation>)

    @Query("SELECT * FROM listening_observations WHERE event_id IN (:eventIds)")
    suspend fun getObservationsForEvents(eventIds: List<Long>): List<ListeningObservation>

    @Query("SELECT DISTINCT event_id FROM listening_observations WHERE observation_key IN (:keys)")
    suspend fun getObservationOwnerIds(keys: List<String>): List<Long>

    @Query(
        "SELECT id, track_id, timestamp, playDuration, source, content_fingerprint, end_timestamp, session_id, tracking_confidence AS trackingConfidence, duration_basis AS durationBasis FROM listening_events WHERE id IN (:ids)"
    )
    suspend fun getReconciliationEventsByIds(ids: List<Long>): List<ExistingEventRef>

    @Query("SELECT * FROM listening_events WHERE id = :id")
    fun getById(id: Long): Flow<ListeningEvent?>

    @Query("SELECT * FROM listening_events WHERE track_id = :trackId ORDER BY timestamp DESC")
    fun eventsForTrack(trackId: Long): Flow<List<ListeningEvent>>

    @Query("SELECT * FROM listening_events WHERE track_id = :trackId ORDER BY timestamp DESC")
    suspend fun getEventsForTrack(trackId: Long): List<ListeningEvent>

    @Query("SELECT * FROM listening_events ORDER BY timestamp DESC")
    fun all(): Flow<List<ListeningEvent>>

    @Query("SELECT EXISTS(SELECT 1 FROM listening_events)")
    fun observeListeningEventWrites(): Flow<Boolean>

    @Query("SELECT * FROM listening_events ORDER BY timestamp DESC LIMIT :limit")
    fun recentEvents(limit: Int): Flow<List<ListeningEvent>>

    @Query(
        "SELECT * FROM listening_events WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC"
    )
    fun eventsInRange(startTime: Long, endTime: Long): Flow<List<ListeningEvent>>

    @Query(
        "SELECT * FROM listening_events WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC"
    )
    suspend fun getEventsInRange(startTime: Long, endTime: Long): List<ListeningEvent>

    /**
     * Load a bounded session page in timestamp and primary-key order.
     */
    @Query(
        """
        SELECT le.id, le.timestamp, le.playDuration, le.end_timestamp AS endTimestamp
        FROM listening_events le
        INNER JOIN tracks t ON t.id = le.track_id
        WHERE le.timestamp >= :afterTimestamp AND le.timestamp <= :endTime
            AND (le.timestamp > :afterTimestamp OR le.id > :afterId)
            AND (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        ORDER BY le.timestamp ASC, le.id ASC
        LIMIT :limit
        """
    )
    suspend fun getSessionPointPage(
        afterTimestamp: Long,
        afterId: Long,
        endTime: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        limit: Int
    ): List<me.avinas.tempo.data.stats.SessionPoint>

    /** Return the actual ID of an accepted, fingerprinted event after the
     * authority-aware reconciliation transaction, or null when absent. */
    @Query(
        "SELECT id FROM listening_events WHERE content_fingerprint = :fingerprint ORDER BY id DESC LIMIT 1"
    )
    suspend fun findIdByFingerprint(fingerprint: String): Long?

    // SQLite REPLACE deletes the original row and cascades away its observations.
    // Inserts must never overwrite an existing owner; explicit updates use @Update.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: ListeningEvent): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(events: List<ListeningEvent>): List<Long>

    // A restore's explicit REPLACE choice updates exact matching events in place.
    // Preserving the primary key prevents accidental duplication of references.
    @Update
    suspend fun updateExistingForRestore(events: List<ListeningEvent>): Int

    /** On-demand audit of removable exact duplicates. Entire groups with source
     * evidence are protected: equal canonical hashes do not prove equal claims.
     * Legacy NULL fingerprints deliberately do not count as proven duplicates.
     */
    @Query(
        """
        SELECT COALESCE(SUM(occurrences - 1), 0) FROM (
            SELECT COUNT(*) AS occurrences
            FROM listening_events
            WHERE content_fingerprint IS NOT NULL
            GROUP BY content_fingerprint
            HAVING COUNT(*) > 1 AND SUM(CASE WHEN EXISTS (
                SELECT 1 FROM listening_observations o WHERE o.event_id = listening_events.id
            ) THEN 1 ELSE 0 END) = 0
        )
        """
    )
    suspend fun countExactFingerprintDuplicates(): Int

    /** Only call after explicit backed-up user confirmation. Exact repeated
     * fingerprints represent the same source, track, time and session; retain
     * the oldest primary key and never touch legacy or evidence-bearing groups.
     */
    @Query(
        """
        DELETE FROM listening_events
        WHERE content_fingerprint IS NOT NULL
          AND id NOT IN (
              SELECT MIN(id) FROM listening_events
              WHERE content_fingerprint IS NOT NULL
              GROUP BY content_fingerprint
          )
          AND content_fingerprint NOT IN (
              SELECT e.content_fingerprint FROM listening_events e
              INNER JOIN listening_observations o ON o.event_id = e.id
              WHERE e.content_fingerprint IS NOT NULL
          )
        """
    )
    suspend fun deleteExactFingerprintDuplicates(): Int

    /**
     * Check if an event already exists for this track within the tolerance window.
     * Used for deduplication during imports.
     */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events 
        WHERE track_id = :trackId 
        AND timestamp BETWEEN :timestampMin AND :timestampMax
    """
    )
    suspend fun countEventsNearTimestamp(trackId: Long, timestampMin: Long, timestampMax: Long): Int

    /**
     * Get all existing timestamps for a set of tracks (for batch deduplication).
     * Returns pairs of (track_id, timestamp) for efficient lookup.
     */
    @Query(
        """
        SELECT track_id, timestamp FROM listening_events 
        WHERE track_id IN (:trackIds)
        ORDER BY track_id, timestamp
    """
    )
    suspend fun getTimestampsForTracks(trackIds: List<Long>): List<TrackTimestamp>

    /** Exact same-source evidence only; proximity or an unrelated play count cannot prove redundancy. */
    @Query(
        """
        SELECT timestamp, COUNT(*) AS occurrences FROM listening_events
        WHERE track_id = :trackId AND timestamp IN (:timestamps)
          AND source IN ('fm.last.import', 'fm.last.import.promoted')
          AND was_skipped = 0
        GROUP BY timestamp
    """
    )
    suspend fun getArchiveCoverage(trackId: Long, timestamps: List<Long>): List<ArchiveCoverageRow>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM listening_events
            WHERE import_batch_id IS NOT NULL OR timestamp_basis IS NOT NULL OR
                duration_basis IS NOT NULL OR skip_basis IS NOT NULL OR import_flags IS NOT NULL
        )
        """
    )
    suspend fun hasImportProvenance(): Boolean

    /**
     * Layer 1: return the set of content fingerprints already present for the
     * given fingerprints. Used to drop exact re-import duplicates in O(1) per hit.
     */
    @Query(
        """
        SELECT DISTINCT content_fingerprint FROM listening_events
        WHERE content_fingerprint IN (:fingerprints)
    """
    )
    suspend fun getExistingFingerprints(fingerprints: List<String>): List<String>

    @Query(
        "SELECT * FROM listening_events WHERE track_id = :trackId AND timestamp = :timestamp AND source = :source AND id <= :maxId ORDER BY id"
    )
    suspend fun getExactRestoreCandidates(
        trackId: Long,
        timestamp: Long,
        source: String,
        maxId: Long
    ): List<ListeningEvent>

    @Query("SELECT * FROM listening_events WHERE content_fingerprint IN (:fingerprints)")
    suspend fun getEventsByFingerprints(fingerprints: List<String>): List<ListeningEvent>

    /** Reconcile semantically identical track rows that entered through different imports.
     * Never equate two non-null, differing provider identifiers or explicit albums.
     */
    @Query(
        """
        SELECT anchor.id AS anchorId, candidate.id AS candidateId
        FROM tracks AS anchor
        INNER JOIN tracks AS candidate
            ON candidate.title = anchor.title AND candidate.artist = anchor.artist
        WHERE anchor.id IN (:trackIds)
          AND (candidate.album IS NULL OR anchor.album IS NULL
               OR TRIM(candidate.album) = '' OR TRIM(anchor.album) = ''
               OR candidate.album = anchor.album COLLATE NOCASE)
          AND (candidate.spotify_id IS NULL OR anchor.spotify_id IS NULL
               OR candidate.spotify_id = anchor.spotify_id)
          AND (candidate.youtube_id IS NULL OR anchor.youtube_id IS NULL
               OR candidate.youtube_id = anchor.youtube_id)
          AND (candidate.musicbrainz_id IS NULL OR anchor.musicbrainz_id IS NULL
               OR candidate.musicbrainz_id = anchor.musicbrainz_id)
        """
    )
    suspend fun getEquivalentTrackIdsForBatch(trackIds: List<Long>): List<EquivalentTrackIdRef>

    /**
     * Layer 2: fetch a lightweight view of existing events for one track within a
     * time range, for cross-source temporal reconciliation. Bounded by the
     * (track_id, timestamp) index so it stays cheap even for large libraries.
     */
    @Query(
        """
        SELECT id, track_id, timestamp, playDuration, source, content_fingerprint, end_timestamp, session_id,
            tracking_confidence AS trackingConfidence, duration_basis AS durationBasis
        FROM listening_events
        WHERE track_id IN (:trackIds)
        AND timestamp BETWEEN :tsMin AND :tsMax
    """
    )
    suspend fun getEventsForReconciliation(
        trackIds: List<Long>,
        tsMin: Long,
        tsMax: Long
    ): List<ExistingEventRef>

    /**
     * Delete a batch of events by id (used to remove lower-authority events that
     * a higher-authority incoming event replaces during reconciliation).
     */
    @Query("DELETE FROM listening_events WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    /**
     * Batch insert with automatic, source-aware deduplication. This is the single
     * chokepoint every import path (Spotify JSON, Last.fm, YouTube Music, ZIP
     * restore) routes through, so the protection lives here.
     *
     * Layer 1 — content fingerprint (idempotency): a deterministic SHA-256 of
     *   (source|track_id|timestamp|playDuration|endTimestamp) is computed for
     *   every incoming event. Any event whose fingerprint already exists in the
     *   DB (or earlier in this same batch) is dropped. This makes re-importing
     *   the same file a complete no-op, immune to timestamp drift.
     *
     * Layer 2 compares nearby plays on the same track using timing evidence and source
     * authority. Explicit playback intervals protect adjacent plays. Spotify's
     * recently-played timestamp is compared against the other recording's end.
     * Only the closest lower-authority match can be replaced.
     */
    @Transaction
    suspend fun insertAllBatchedWithDedup(
        events: List<ListeningEvent>,
        replaceExistingOnMatch: Boolean = false,
        trackScope: ReconciliationTrackScope = ReconciliationTrackScope.SOURCE_DEFAULT
    ): InsertResult {
        if (events.isEmpty()) return InsertResult(0, 0)

        // ── Layer 1: fingerprint every incoming event ──────────────────────
        val withFp = events.map { event ->
            val normalized = ListeningImportPolicy.normalizeTiming(event)
            // Recompute after local track-id remapping and duration repair. An
            // exported fingerprint belongs to the original DB, not this one.
            // Incoming IDs belong to the caller's database, never to an insert here.
            // Only the exact-match update path below may assign a verified local ID.
            normalized.copy(id = 0, contentFingerprint = EventFingerprint.compute(normalized))
        }

        val incomingFps = withFp.mapNotNull { it.contentFingerprint }.distinct()
        val existingFps: Set<String> =
            if (incomingFps.isEmpty()) {
                emptySet()
            } else {
                incomingFps.chunked(900).flatMap { getExistingFingerprints(it) }.toSet()
            }

        // In SKIP mode, an exact reimport is a no-op. Under explicit REPLACE,
        // refresh changed metadata on the existing play without changing its ID.
        val existingRows = if (replaceExistingOnMatch && existingFps.isNotEmpty()) {
            existingFps.chunked(900).flatMap { getEventsByFingerprints(it) }
                .groupBy { it.contentFingerprint }
                .mapNotNull { (fingerprint, matches) ->
                    matches.singleOrNull()?.let { fingerprint to it }
                }.toMap()
        } else {
            emptyMap()
        }
        val toUpdate = ArrayList<ListeningEvent>()
        val seenFp = HashSet<String>(incomingFps.size)
        val layer1Survivors = ArrayList<ListeningEvent>(withFp.size)
        var skipped = 0
        for (e in withFp) {
            val fp = e.contentFingerprint
            if (fp != null && !seenFp.add(fp)) {
                skipped++
            } else if (fp != null && fp in existingFps) {
                val old = if (replaceExistingOnMatch) existingRows[fp] else null
                if (old != null && old.source == e.source && e.copy(id = old.id) != old) {
                    toUpdate.add(e.copy(id = old.id))
                } else {
                    skipped++
                }
            } else {
                layer1Survivors.add(e)
            }
        }
        if (toUpdate.isNotEmpty()) updateExistingForRestore(toUpdate)

        // ── Layer 2: cross-source temporal reconciliation ──────────────────
        val insertedIds = ArrayList<Long>(layer1Survivors.size)
        var replacedCount = 0

        // Pre-group aliases BEFORE reconciling: two separate track IDs in this
        // very same batch must share the same candidate slots. Otherwise each
        // track group sees only the DB, both appear new, and both are written.
        // Live-only single-event saves skip the alias queries for low latency.
        val importedBatch =
            trackScope == ReconciliationTrackScope.COMPATIBLE_ALIASES ||
                (
                    trackScope != ReconciliationTrackScope.EXACT_TRACK &&
                        layer1Survivors.any { SourceAuthority.profile(it.source).isImport }
                    )
        val equivalentByTrackId = HashMap<Long, List<Long>>()
        if (importedBatch) {
            // One indexed metadata lookup per 800 tracks, NOT one DB query
            // per imported event. Large historical restores stay bounded.
            for (ids in layer1Survivors.map { it.track_id }.distinct().chunked(800)) {
                val byAnchor = getEquivalentTrackIdsForBatch(ids)
                    .groupBy({ it.anchorId }, { it.candidateId })
                for (trackId in ids) {
                    equivalentByTrackId[trackId] =
                        byAnchor[trackId].orEmpty().ifEmpty { listOf(trackId) }
                }
            }
        }
        val groups = ListeningEventReconciliation.partition(layer1Survivors, equivalentByTrackId)
        for (trackEvents in groups) {
            val equivalentTrackIds = trackEvents.flatMap { event ->
                equivalentByTrackId[event.track_id].orEmpty() + event.track_id
            }.distinct()
            val existing = linkedMapOf<Long, ExistingEventRef>()
            for (window in ListeningEventReconciliation.windows(trackEvents)) {
                // SQLite's bind-variable limit applies even when many old
                // track rows normalize to the same artist/title identity.
                for (ids in equivalentTrackIds.chunked(800)) {
                    getEventsForReconciliation(ids, window.first, window.last)
                        .forEach { existing[it.id] = it }
                }
            }

            // A previously observed source anchor can be outside the canonical
            // event's current temporal window after an authority replacement.
            val exactKeys = trackEvents.map { event ->
                ListeningObservation.key(
                    ListeningEventReconciliation.observationKey(
                        event.track_id,
                        ListeningImportPolicy.Play(event)
                    )
                )
            }.distinct()
            val exactOwners = exactKeys.chunked(800)
                .flatMap { getObservationOwnerIds(it) }.distinct()
            exactOwners.filterNot { it in existing }.chunked(800).forEach { ids ->
                getReconciliationEventsByIds(ids).forEach { existing[it.id] = it }
            }
            val persisted = existing.keys.toList().chunked(800)
                .flatMap { getObservationsForEvents(it) }
                .groupBy({ it.eventId }, { it.toObservation() })
                .mapValues { (_, observations) -> observations.toSet() }
            val slots = existing.values.map { row ->
                ListeningEventReconciliation.Slot(
                    play = ListeningImportPolicy.Play(
                        row.timestamp,
                        row.end_timestamp,
                        row.playDuration,
                        row.source,
                        row.session_id
                    ),
                    existingId = row.id,
                    trackId = row.track_id,
                    trackingConfidence = row.trackingConfidence,
                    durationBasis = row.durationBasis
                )
            }

            val plan = ListeningEventReconciliation.plan(
                incomingEvents = trackEvents,
                existingSlots = slots,
                equivalentByTrackId = equivalentByTrackId,
                replaceExistingOnMatch = replaceExistingOnMatch,
                persistedObservations = persisted
            )
            skipped += plan.skipped
            // Commit each candidate group before the next loads its snapshot.
            // The enclosing Room transaction still makes the entire import atomic.
            // The planner has captured the old evidence before cascading deletion.
            plan.toDelete.toList().chunked(900).forEach { ids ->
                check(deleteByIds(ids) == ids.size) {
                    "Reconciliation owner changed during transaction"
                }
            }
            replacedCount += plan.toDelete.size
            val ids = plan.toInsert.chunked(BATCH_SIZE).flatMap { insertAll(it) }
            check(ids.size == plan.toInsert.size && ids.all { it > 0 }) {
                "Reconciliation insert did not return a local owner"
            }
            check(plan.insertedObservations.size == ids.size)
            insertedIds.addAll(ids)
            val evidence = ArrayList<ListeningObservation>()
            for ((owner, observations) in plan.retainedObservations) {
                for (observation in observations - persisted[owner].orEmpty()) {
                    evidence.add(ListeningObservation.from(owner, observation))
                }
            }
            for ((owner, observations) in ids.zip(plan.insertedObservations)) {
                for (observation in observations) {
                    evidence.add(ListeningObservation.from(owner, observation))
                }
            }
            evidence.chunked(BATCH_SIZE).forEach { insertObservations(it) }
        }

        return InsertResult(
            inserted = insertedIds.size,
            skipped = skipped,
            replaced = replacedCount + toUpdate.size,
            updated = toUpdate.size,
            insertedIds = insertedIds
        )
    }

    /**
     * Live tracking expects one result per input in input order. Preserve sequential
     * reconciliation (later events observe earlier inserts), but commit the window
     * atomically and use Room's actual inserted IDs, not a second fingerprint lookup.
     * Zero means duplicate; an exception rolls back the whole window.
     */
    @Transaction
    suspend fun insertReconciledInOrder(events: List<ListeningEvent>): List<Long> =
        events.map { event ->
            val result = insertAllBatchedWithDedup(listOf(event))
            if (result.inserted == 0) 0L else result.insertedIds.single()
        }

    /**
     * Batch insert with chunking for large imports.
     */
    @Transaction
    suspend fun insertAllBatched(events: List<ListeningEvent>): List<Long> {
        val results = mutableListOf<Long>()
        events.chunked(BATCH_SIZE).forEach { batch ->
            results.addAll(insertAll(batch))
        }
        return results
    }

    /**
     * Result of a deduplicating insert operation.
     *
     * @param inserted  events newly written to the database
     * @param skipped   incoming events dropped because an equal/higher-authority
     *                  duplicate already existed (fingerprint or temporal match)
     * @param replaced  existing lower-authority events deleted because a more
     *                  trustworthy incoming event represented the same play
     *                   (cross-source reconciliation). Always 0 for same-source imports.
     */
    data class InsertResult(
        // Physical insert count: includes a row that replaced a previous play.
        val inserted: Int,
        val skipped: Int,
        val replaced: Int = 0,
        // Exact-fingerprint metadata updates are counted in replaced, not inserted.
        val updated: Int = 0,
        // Actual Room-generated IDs of physical inserts, in insertion order.
        val insertedIds: List<Long> = emptyList()
    ) {
        val total: Int get() = inserted + skipped
        val newlyAdded: Int get() = (inserted - replaced + updated).coerceAtLeast(0)
    }

    /**
     * Simple data class for timestamp lookup.
     */
    data class TrackTimestamp(val track_id: Long, val timestamp: Long)

    /**
     * Lightweight view of an existing event used for cross-source reconciliation.
     * Field names match the underlying column names so Room can map them directly.
     */
    data class EquivalentTrackIdRef(val anchorId: Long, val candidateId: Long)

    data class ExistingEventRef(
        val id: Long,
        val track_id: Long,
        val timestamp: Long,
        val playDuration: Long,
        val source: String,
        val content_fingerprint: String?,
        val end_timestamp: Long?,
        val session_id: String?,
        val trackingConfidence: String? = null,
        val durationBasis: String? = null
    )

    /** Desktop source → count breakdown. */
    data class SourceCount(val source: String, val cnt: Int)

    /** Artist name → count. */
    data class ArtistCount(val artist: String, val cnt: Int)

    /** Track title + artist → count. */
    data class TrackCount(val title: String, val artist: String, val cnt: Int)

    @Delete
    suspend fun delete(event: ListeningEvent)

    @Query("DELETE FROM listening_events WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM listening_events WHERE track_id = :trackId")
    suspend fun deleteByTrackId(trackId: Long)

    @Query("SELECT * FROM listening_events WHERE track_id = :trackId ORDER BY id LIMIT :limit")
    suspend fun getTrackMovePage(trackId: Long, limit: Int): List<ListeningEvent>

    data class TrackHistoryMoveResult(val moved: Int, val deduplicated: Int)

    /**
     * Explicit track identity merge. Re-key evidence even when its canonical owner
     * belongs to another track. Never discard ambiguous evidence-bearing history.
     * Ordinary rows still use the existing reconciliation policy against the
     * resolved target only; rows carrying evidence require a proven exact match.
     * All changes participate in the enclosing track-merge transaction.
     */
    @Transaction
    suspend fun mergeTrackHistory(
        sourceTrackId: Long,
        targetTrackId: Long
    ): TrackHistoryMoveResult {
        require(sourceTrackId != targetTrackId)
        // Source aliases can have observations owned by surviving events elsewhere.
        // Recompute keys before either track or any of its events can be deleted.
        while (true) {
            val page = getObservationTrackPage(sourceTrackId, BATCH_SIZE)
            if (page.isEmpty()) break
            val remapped = page.map { row ->
                ListeningObservation.from(
                    row.eventId,
                    row.toObservation().copy(trackId = targetTrackId)
                )
            }
            deleteObservations(page)
            insertObservations(remapped)
        }
        var moved = 0
        var deduplicated = 0
        while (true) {
            val page = getTrackMovePage(sourceTrackId, BATCH_SIZE)
            if (page.isEmpty()) break
            val byOwner = getObservationsForEvents(page.map { it.id }).groupBy { it.eventId }
            for (old in page) {
                val target = old.copy(track_id = targetTrackId, contentFingerprint = null)
                val normalized = target.copy(contentFingerprint = EventFingerprint.compute(target))
                val evidence = byOwner[old.id].orEmpty()
                if (evidence.isEmpty()) {
                    // Remove the original first, avoiding alias self-matches. Rollback
                    // restores it if any subsequent write fails.
                    check(deleteById(old.id) == 1)
                    val result = insertAllBatchedWithDedup(
                        listOf(normalized),
                        trackScope = ReconciliationTrackScope.EXACT_TRACK
                    )
                    moved += result.newlyAdded
                    deduplicated += 1 - result.newlyAdded
                    continue
                }
                val exact = getEventsByFingerprints(
                    listOf(requireNotNull(normalized.contentFingerprint))
                )
                    .filter {
                        it.track_id == targetTrackId &&
                            ListeningImportPolicy.Play(it) == ListeningImportPolicy.Play(normalized)
                    }
                    .singleOrNull()
                val targetEvidence = exact?.let {
                    getObservationsForEvents(listOf(it.id))
                }.orEmpty()
                // Distinct claims from the same provider cannot safely be attributed
                // to one play. Even exact canonical equality is insufficient then.
                val left = evidence.map { it.toObservation() }.toSet()
                val right = targetEvidence.map { it.toObservation() }.toSet()
                val conflict = left.any { x ->
                    right.any { y ->
                        x.play.source == y.play.source && x != y
                    }
                }
                if (exact != null && !conflict) {
                    insertObservations(left.map { ListeningObservation.from(exact.id, it) })
                    check(deleteById(old.id) == 1)
                    deduplicated++
                } else {
                    // Preserve the original ID and every claim, including evidence
                    // that refers to another compatible track.
                    check(updateExistingForRestore(listOf(normalized)) == 1)
                    moved++
                }
            }
        }
        return TrackHistoryMoveResult(moved, deduplicated)
    }

    /** Delete all listening events for one track. */
    @Query("DELETE FROM listening_events WHERE track_id = :trackId")
    suspend fun deleteEventsForTrack(trackId: Long): Int

    /**
     * Keyset page of events for backup export. Rows are fetched in id order,
     * page after page, so the full history is never materialized in memory at
     * once. Pass the last seen id as [afterId], starting at 0.
     *
     * [maxId] caps the scan at the snapshot boundary captured before the export
     * began. Live tracking keeps inserting rows during a backup; rows above the
     * boundary are excluded so the archive never contains events whose track row
     * is missing from the same snapshot (those would be silently dropped on
     * restore).
     */
    @Query(
        "SELECT * FROM listening_events WHERE id > :afterId AND id <= :maxId ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getEventsPage(afterId: Long, maxId: Long, limit: Int): List<ListeningEvent>

    /** Highest event id at the moment of the call — export snapshot boundary. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM listening_events")
    suspend fun getMaxEventId(): Long

    // Enhanced Engagement Queries

    /**
     * Get total skip count for a track.
     */
    @Query("SELECT COUNT(*) FROM listening_events WHERE track_id = :trackId AND was_skipped = 1")
    suspend fun getSkipCountForTrack(trackId: Long): Int

    /**
     * Get total replay count for a track.
     */
    @Query("SELECT COUNT(*) FROM listening_events WHERE track_id = :trackId AND is_replay = 1")
    suspend fun getReplayCountForTrack(trackId: Long): Int

    /**
     * Get average completion percentage for a track.
     */
    @Query(
        "SELECT AVG(CASE WHEN completionPercentage = 0 AND was_skipped = 0 AND (source LIKE '%.import%' OR source LIKE 'desktop:%') THEN NULL ELSE completionPercentage END) FROM listening_events WHERE track_id = :trackId"
    )
    suspend fun getAverageCompletionForTrack(trackId: Long): Float?

    /**
     * Get full play count for a track (completion >= 80%).
     */
    @Query(
        "SELECT COUNT(*) FROM listening_events WHERE track_id = :trackId AND completionPercentage >= 80"
    )
    suspend fun getFullPlayCountForTrack(trackId: Long): Int

    /**
     * Get last play timestamp for a track.
     */
    @Query("SELECT MAX(timestamp) FROM listening_events WHERE track_id = :trackId")
    suspend fun getLastPlayTimestampForTrack(trackId: Long): Long?

    /**
     * Get first play timestamp for a track.
     */
    @Query("SELECT MIN(timestamp) FROM listening_events WHERE track_id = :trackId")
    suspend fun getFirstPlayTimestampForTrack(trackId: Long): Long?

    /**
     * Get total play count for a specific track.
     */
    @Query("SELECT COUNT(*) FROM listening_events WHERE track_id = :trackId")
    suspend fun countByTrackId(trackId: Long): Int

    /**
     * Check if a track was recently played (within specified milliseconds).
     * Used for replay detection.
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM listening_events 
            WHERE track_id = :trackId 
            AND timestamp >= :sinceTimestamp
        )
    """
    )
    suspend fun wasRecentlyPlayed(trackId: Long, sinceTimestamp: Long): Boolean

    /**
     * Get events by session ID.
     */
    @Query("SELECT * FROM listening_events WHERE session_id = :sessionId ORDER BY timestamp ASC")
    suspend fun getEventsBySessionId(sessionId: String): List<ListeningEvent>

    /**
     * Get total listening time in a time range.
     */
    @Query(
        "SELECT COALESCE(SUM(playDuration), 0) FROM listening_events WHERE timestamp >= :startTime AND timestamp <= :endTime"
    )
    suspend fun getTotalListeningTime(startTime: Long, endTime: Long): Long

    /**
     * Get skip rate for a time range.
     */
    @Query(
        """
        SELECT CAST(SUM(CASE WHEN was_skipped = 1 THEN 1 ELSE 0 END) AS FLOAT) / COUNT(*) 
        FROM listening_events 
        WHERE timestamp >= :startTime AND timestamp <= :endTime
    """
    )
    suspend fun getSkipRate(startTime: Long, endTime: Long): Float?

    /**
     * Get average completion for a time range.
     */
    @Query(
        "SELECT AVG(CASE WHEN completionPercentage = 0 AND was_skipped = 0 AND (source LIKE '%.import%' OR source LIKE 'desktop:%') THEN NULL ELSE completionPercentage END) FROM listening_events WHERE timestamp >= :startTime AND timestamp <= :endTime"
    )
    suspend fun getAverageCompletion(startTime: Long, endTime: Long): Float?

    /**
     * Historical Spotify /recently-played never reported listening duration.
     * Older builds incorrectly invented play minutes and completion for this
     * exact source. Preview the count before any user-authorized correction.
     */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events
        WHERE source = 'com.spotify.music.import'
          AND (playDuration > 0 OR completionPercentage != 0 OR was_skipped = 1)
    """
    )
    suspend fun countUnverifiableSpotifyApiPlays(): Int

    @Query(
        """
        SELECT COUNT(*) FROM listening_events
        WHERE source LIKE '%reconstructed%'
    """
    )
    suspend fun countReconstructedHistoryPlays(): Int

    /**
     * Opt-in lossless-for-play-count repair: keep IDs, track links, timestamps,
     * and source; clear only API fields that the endpoint never supplied.
     * Clear fingerprint so future reconciliation can rebuild it; legacy null
     * fingerprints remain supported by the temporal-dedup layer.
     */
    @Query(
        """
        UPDATE listening_events
        SET playDuration = 0,
            completionPercentage = 0,
            was_skipped = 0,
            content_fingerprint = NULL
        WHERE source = 'com.spotify.music.import'
          AND (playDuration > 0 OR completionPercentage != 0 OR was_skipped = 1)
    """
    )
    suspend fun clearUnverifiableSpotifyApiEstimates(): Int

    @Query("SELECT COUNT(*) FROM listening_events")
    suspend fun getCount(): Int

    /**
     * Delete all listening events for tracks belonging to a specific artist.
     * Returns the number of deleted rows.
     */
    @Query(
        """
        DELETE FROM listening_events 
        WHERE track_id IN (SELECT id FROM tracks WHERE LOWER(artist) = LOWER(:artistName))
    """
    )
    suspend fun deleteByArtist(artistName: String): Int

    /**
     * Get the timestamp of the very first listening event (earliest data point).
     */
    @Query("SELECT MIN(timestamp) FROM listening_events")
    suspend fun getEarliestEventTimestamp(): Long?

    /**
     * Get total listening time excluding imported events.
     * Only counts events from actual app usage (real-time tracking).
     */
    @Query(
        """
        SELECT COALESCE(SUM(playDuration), 0) FROM listening_events 
        WHERE source NOT LIKE '%import%'
    """
    )
    suspend fun getRealListeningTimeMs(): Long

    /**
     * Get total play count excluding imported events.
     * Only counts events from actual app usage (real-time tracking).
     */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events 
        WHERE source NOT LIKE '%import%'
    """
    )
    suspend fun getRealPlayCount(): Int

    /**
     * Counts for the anonymous daily listening-activity aggregate.
     *
     * Both return numbers only — never which track, artist or app — so the aggregate cannot
     * carry listening content even by accident. Imported history is excluded so the figure
     * reflects tracked listening rather than a one-off bulk import.
     *
     * The window is bounded rather than open-ended so one day's figure describes exactly one
     * calendar day. A rolling `>= since` window drifts with whenever the worker happened to
     * run — a 09:00 run covers 09:00-to-09:00, mixing two afternoons and double-counting
     * yesterday's tail — and it files the result under a day it does not describe.
     */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events
        WHERE timestamp >= :fromMillis AND timestamp < :toMillis AND source NOT LIKE '%import%'
    """
    )
    suspend fun getTrackedPlayCountBetween(fromMillis: Long, toMillis: Long): Int

    @Query(
        """
        SELECT COUNT(DISTINCT source) FROM listening_events
        WHERE timestamp >= :fromMillis AND timestamp < :toMillis AND source NOT LIKE '%import%'
    """
    )
    suspend fun getDistinctTrackedSourcesBetween(fromMillis: Long, toMillis: Long): Int

    // ─── Desktop-specific stats queries ──────────────────────────────────────

    /**
     * Total number of plays received from the desktop satellite.
     */
    @Query("SELECT COUNT(*) FROM listening_events WHERE source LIKE 'desktop:%'")
    suspend fun getDesktopPlayCount(): Int

    /**
     * Total listening time (ms) from desktop sources.
     */
    @Query(
        "SELECT COALESCE(SUM(playDuration), 0) FROM listening_events WHERE source LIKE 'desktop:%'"
    )
    suspend fun getDesktopListeningTimeMs(): Long

    /**
     * Breakdown of desktop plays grouped by source app (e.g., "desktop:Spotify Desktop").
     * Returns source → count pairs, ordered by count descending.
     */
    @Query(
        """
        SELECT source, COUNT(*) as cnt 
        FROM listening_events 
        WHERE source LIKE 'desktop:%'
        GROUP BY source 
        ORDER BY cnt DESC
    """
    )
    suspend fun getDesktopSourceBreakdown(): List<SourceCount>

    /**
     * Top artist played from desktop, by count.
     */
    @Query(
        """
        SELECT t.artist, COUNT(*) as cnt
        FROM listening_events le
        INNER JOIN tracks t ON le.track_id = t.id
        WHERE le.source LIKE 'desktop:%'
        GROUP BY t.artist
        ORDER BY cnt DESC
        LIMIT 1
    """
    )
    suspend fun getDesktopTopArtist(): ArtistCount?

    /**
     * Top track played from desktop, by count.
     */
    @Query(
        """
        SELECT t.title, t.artist, COUNT(*) as cnt
        FROM listening_events le
        INNER JOIN tracks t ON le.track_id = t.id
        WHERE le.source LIKE 'desktop:%'
        GROUP BY t.title, t.artist
        ORDER BY cnt DESC
        LIMIT 1
    """
    )
    suspend fun getDesktopTopTrack(): TrackCount?

    /**
     * Count of desktop plays in a given time range.
     */
    @Query(
        """
        SELECT COUNT(*) FROM listening_events 
        WHERE source LIKE 'desktop:%' 
        AND timestamp >= :startTime AND timestamp <= :endTime
    """
    )
    suspend fun getDesktopPlayCountInRange(startTime: Long, endTime: Long): Int

    /**
     * Total desktop listening time (ms) in a given time range.
     */
    @Query(
        """
        SELECT COALESCE(SUM(playDuration), 0) FROM listening_events 
        WHERE source LIKE 'desktop:%' 
        AND timestamp >= :startTime AND timestamp <= :endTime
    """
    )
    suspend fun getDesktopListeningTimeMsInRange(startTime: Long, endTime: Long): Long
}

/** Multiplicity matters when more than one archived play shares a timestamp. */
data class ArchiveCoverageRow(val timestamp: Long, val occurrences: Long)
