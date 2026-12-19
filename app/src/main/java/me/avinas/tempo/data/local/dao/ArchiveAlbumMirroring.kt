package me.avinas.tempo.data.local.dao

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.entities.ScrobbleArchive

/**
 * Reapply album identity corrections and manual album decisions to archive rows
 * written by import or restore.
 * Call inside the same transaction as the archive write. Candidate queries are
 * bounded by distinct titles; the guarded write rechecks all identity evidence.
 */
internal suspend fun TrackDao.mirrorManualAlbumsForArchives(rows: List<ScrobbleArchive>): Int {
    if (rows.isEmpty()) return 0
    val candidates = rows.map { it.trackTitle }.distinct().chunked(256).flatMap { titles ->
        currentCoroutineContext().ensureActive()
        getManualAlbumArchiveIdentities(titles)
    }.distinctBy { it.id }.groupBy { ScrobbleArchive.generateTrackHash(it.artist, it.title) }
    val now = System.currentTimeMillis()
    var changed = 0
    val hashes = rows.map { it.trackHash }.distinct()
    val correctedTitles = HashMap<Pair<String, String>, String?>()
    for (page in hashes.chunked(256)) {
        currentCoroutineContext().ensureActive()
        for (identity in getAutomaticArchiveAlbumIdentities(page)) {
            val key = identity.artistName to identity.albumTitle
            if (!correctedTitles.containsKey(key)) {
                correctedTitles[key] = correctedAutomaticAlbumTitle(null, key.first, key.second)
            }
            val title = correctedTitles[key] ?: continue
            if (title != identity.albumTitle) {
                changed +=
                    applyArchiveAlbumCorrection(identity.trackHash, identity.albumTitle, title, now)
            }
        }
    }
    for (hash in hashes) {
        currentCoroutineContext().ensureActive()
        val candidate = candidates[hash]?.singleOrNull() ?: continue
        changed += mirrorManualAlbumToArchive(candidate.id, hash, now)
    }
    return changed
}
