package me.avinas.tempo.data.local.dao

import androidx.room.withTransaction
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.lastfm.lastFmTrackLength
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track

internal data class VerifiedArchivePromotion(
    val track: Track,
    val isNewTrack: Boolean,
    val eventsCreated: Int,
    val alreadyCovered: Int
)

/** Retire compressed history only after every play has exact, durable coverage. */
internal suspend fun AppDatabase.promoteVerifiedArchive(
    snapshot: ScrobbleArchive,
    completionPercentage: Int,
    replayThresholdMs: Long
): VerifiedArchivePromotion {
    val timestamps = ArchiveTimestampCodec.decompress(snapshot.timestampsBlob)
    check(timestamps.isNotEmpty()) {
        "Archived timestamps are unreadable; original history was retained"
    }
    val required = timestamps.groupingBy { it }.eachCount()
    return withTransaction {
        val archive = scrobbleArchiveDao()
        check(archive.getById(snapshot.id) == snapshot) {
            "Archive changed during promotion; retry"
        }
        val tracks = trackDao()
        val aliases = trackAliasDao()
        val recordingId = snapshot.musicbrainzId?.takeIf { it.isNotBlank() }
        // Exact names, explicit aliases and recording-ID evidence must agree.
        val candidates = (
            tracks.findExactIdentityCandidates(snapshot.trackTitle, snapshot.artistName) +
                listOfNotNull(
                    aliases.findAliasTargetTrack(snapshot.trackTitle, snapshot.artistName)
                ) +
                (recordingId?.let { tracks.findMusicBrainzIdentityCandidates(it) }.orEmpty())
            ).distinctBy { it.id }
        check(candidates.size <= 1) { "Ambiguous track identity; original history was retained" }
        val existing = candidates.singleOrNull()
        val track = if (existing != null) {
            check(!aliases.hasForeignAlias(snapshot.trackTitle, snapshot.artistName, existing.id)) {
                "Conflicting track aliases; original history was retained"
            }
            check(
                recordingId == null || existing.musicbrainzId.isNullOrBlank() ||
                    recordingId == existing.musicbrainzId
            ) {
                "Conflicting recording identity; original history was retained"
            }
            existing
        } else {
            val newTrack = Track(
                title = snapshot.trackTitle,
                artist = snapshot.artistName,
                album = snapshot.albumName,
                duration = null,
                albumArtUrl = snapshot.albumArtUrl,
                spotifyId = null,
                musicbrainzId = recordingId
            )
            val id = tracks.insert(newTrack)
            check(id > 0L) { "Could not create track for archive promotion" }
            checkNotNull(tracks.getTrackById(id)) { "Promoted track no longer exists" }
        }
        val events = listeningEventDao()
        val remaining = HashMap<Long, Long>()
        for (chunk in required.keys.chunked(256)) {
            currentCoroutineContext().ensureActive()
            events.getArchiveCoverage(track.id, chunk).forEach {
                remaining[it.timestamp] =
                    it.occurrences
            }
        }
        var previous: Long? = null
        val pending = ArrayList<ListeningEvent>()
        val knownDuration = lastFmTrackLength(track) {
            enrichedMetadataDao().getTrackDurationForPersistence(track.id)
        }
        for (timestamp in timestamps) {
            currentCoroutineContext().ensureActive()
            val last = previous
            val replay = last != null && timestamp >= last &&
                last >=
                timestamp.coerceAtLeast(Long.MIN_VALUE + replayThresholdMs) - replayThresholdMs
            previous = timestamp
            val covered = remaining[timestamp] ?: 0L
            if (covered > 0L) {
                remaining[timestamp] = covered - 1L
                continue
            }
            pending += ListeningEvent(
                track_id = track.id,
                timestamp = timestamp,
                playDuration = knownDuration ?: 0L,
                completionPercentage = completionPercentage,
                source = "fm.last.import.promoted",
                isReplay = replay,
                estimatedDurationMs = knownDuration,
                endTimestamp = knownDuration?.takeIf { timestamp <= Long.MAX_VALUE - it }?.let {
                    timestamp +
                        it
                }
            )
        }
        val result = events.insertAllBatchedWithDedup(pending)
        // A nearby or equivalent-track match may be reasonable for ordinary
        // deduplication, but cannot prove safe retirement. Roll back everything.
        check(events.hasCompleteArchiveCoverage(track.id, required)) {
            "Could not verify all archived plays after reconciliation; original history was retained"
        }
        check(archive.deleteById(snapshot.id) == 1) { "Archive disappeared during promotion" }
        VerifiedArchivePromotion(
            track,
            existing == null,
            result.newlyAdded,
            timestamps.size - pending.size
        )
    }
}
