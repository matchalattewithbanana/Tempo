package me.avinas.tempo.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao

/** Explicit, resumable-by-rerun maintenance. Never changes the archived plays themselves. */
@Singleton
class ArchiveSummaryMaintenance @Inject constructor(
    private val archive: ScrobbleArchiveDao,
    private val transactions: DatabaseTransactionRunner,
    private val stats: StatsRepository
) {
    data class Result(
        val checked: Int,
        val repaired: Int,
        val unreadable: Int,
        val concurrentChanges: Int
    )

    private val mutex = Mutex()

    suspend fun repair(): Result = mutex.withLock {
        try {
            archive.repairSummaries(transactions)
        } finally {
            // Earlier batches may have committed even when a later batch fails or is cancelled.
            stats.invalidateCache()
        }
    }
}

/** A fixed high-water mark and small write transactions keep maintenance bounded. */
internal suspend fun ScrobbleArchiveDao.repairSummaries(
    transactions: DatabaseTransactionRunner
): ArchiveSummaryMaintenance.Result = withContext(Dispatchers.IO) {
    val maxId = getMaxArchiveId()
    var afterId = 0L
    var checked = 0
    var repaired = 0
    var unreadable = 0
    var concurrentChanges = 0
    while (afterId < maxId) {
        currentCoroutineContext().ensureActive()
        val page = getArchiveRepairPage(afterId, maxId, 64)
        if (page.isEmpty()) break
        val changes = page.mapNotNull { row ->
            currentCoroutineContext().ensureActive()
            checked++
            val timestamps = ArchiveTimestampCodec.decompress(row.timestampsBlob)
            if (timestamps.isEmpty()) {
                unreadable++
                null
            } else if (
                row.playCount != timestamps.size ||
                row.firstScrobble != timestamps.first() ||
                row.lastScrobble != timestamps.last()
            ) {
                Triple(row, timestamps.size, timestamps.first() to timestamps.last())
            } else {
                null
            }
        }
        if (changes.isNotEmpty()) {
            val affected = transactions.run {
                changes.sumOf { (row, count, bounds) ->
                    currentCoroutineContext().ensureActive()
                    repairArchiveSummary(
                        row.id,
                        row.timestampsBlob,
                        row.playCount,
                        row.firstScrobble,
                        row.lastScrobble,
                        count,
                        bounds.first,
                        bounds.second,
                        System.currentTimeMillis()
                    )
                }
            }
            repaired += affected
            concurrentChanges += changes.size - affected
        }
        afterId = page.last().id
    }
    ArchiveSummaryMaintenance.Result(checked, repaired, unreadable, concurrentChanges)
}
