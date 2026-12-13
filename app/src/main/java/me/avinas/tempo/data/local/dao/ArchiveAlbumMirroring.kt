package me.avinas.tempo.data.local.dao

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.entities.ScrobbleArchive

/**
 * Reapply manual album decisions to archive rows written by import or restore.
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
    for (hash in rows.map { it.trackHash }.distinct()) {
        currentCoroutineContext().ensureActive()
        val candidate = candidates[hash]?.singleOrNull() ?: continue
        changed += mirrorManualAlbumToArchive(candidate.id, hash, now)
    }
    return changed
}
