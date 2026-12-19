package me.avinas.tempo.data.local.dao

import androidx.room.withTransaction
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive

/**
 * Retire an archive only if every decoded play is already represented by an
 * exact Last.fm timestamp on one unambiguous active track. In particular,
 * a count, fuzzy identity, or nearby cross-provider event is not evidence.
 */
internal suspend fun AppDatabase.pruneCoveredArchive(snapshot: ScrobbleArchive): Boolean {
    val timestamps = ArchiveTimestampCodec.decompress(snapshot.timestampsBlob)
    if (timestamps.isEmpty()) return false
    // The legacy format can encode multiple plays at one timestamp. Preserve
    // their multiplicity, rather than treating a single active event as coverage.
    val required = timestamps.groupingBy { it }.eachCount()
    return withTransaction {
        val archives = scrobbleArchiveDao()
        if (archives.getById(snapshot.id) != snapshot) return@withTransaction false
        val track = trackDao().findExactIdentityCandidates(snapshot.trackTitle, snapshot.artistName)
            .singleOrNull() ?: return@withTransaction false
        if (trackAliasDao().hasForeignAlias(snapshot.trackTitle, snapshot.artistName, track.id)) {
            return@withTransaction false
        }
        if (!snapshot.musicbrainzId.isNullOrBlank() && !track.musicbrainzId.isNullOrBlank() &&
            snapshot.musicbrainzId != track.musicbrainzId
        ) {
            return@withTransaction false
        }
        if (!listeningEventDao().hasCompleteArchiveCoverage(track.id, required)) {
            return@withTransaction false
        }
        archives.deleteById(snapshot.id) == 1
    }
}

/** Shared exact timestamp/multiplicity postcondition for pruning and promotion. */
internal suspend fun ListeningEventDao.hasCompleteArchiveCoverage(
    trackId: Long,
    required: Map<Long, Int>
): Boolean {
    for (chunk in required.keys.chunked(256)) {
        currentCoroutineContext().ensureActive()
        val actual = getArchiveCoverage(trackId, chunk).associate { it.timestamp to it.occurrences }
        if (chunk.any { (actual[it] ?: 0L) < required.getValue(it).toLong() }) return false
    }
    return required.isNotEmpty()
}
