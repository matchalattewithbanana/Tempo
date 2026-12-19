package me.avinas.tempo.data.local.dao

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.ArchiveTimestampCodec

private const val ARCHIVE_COUNT_PAGE_SIZE = 256

/**
 * Count every readable archived timestamp in the inclusive interval.
 * A starting high-water ID prevents new rows from extending the scan forever.
 * This is a bounded scan, not a transactionally isolated snapshot of concurrent edits.
 */
internal suspend fun ScrobbleArchiveDao.countDecodedPlaysInRange(
    startTime: Long,
    endTime: Long
): Int = withContext(Dispatchers.IO) {
    if (startTime > endTime) return@withContext 0
    val maxId = getMaxArchiveId()
    var afterId = 0L
    var total = 0
    while (afterId < maxId) {
        currentCoroutineContext().ensureActive()
        val page = getTimestampPageInDateRange(
            startTime,
            endTime,
            afterId,
            maxId,
            ARCHIVE_COUNT_PAGE_SIZE
        )
        if (page.isEmpty()) break
        for (row in page) {
            currentCoroutineContext().ensureActive()
            val count = ArchiveTimestampCodec.decompress(row.timestampsBlob)
                .count { it in startTime..endTime }
            total = Math.addExact(total, count)
        }
        afterId = page.last().id
        if (page.size < ARCHIVE_COUNT_PAGE_SIZE) break
    }
    total
}
