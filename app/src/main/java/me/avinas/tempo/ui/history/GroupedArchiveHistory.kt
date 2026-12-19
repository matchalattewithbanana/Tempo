package me.avinas.tempo.ui.history

import java.util.PriorityQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.entities.ScrobbleArchive

internal data class GroupedArchiveCursor(val timestamp: Long, val id: Long)

internal data class GroupedArchivePage(
    val items: List<ArchiveHistoryItem>,
    val hasMore: Boolean,
    val maxId: Long
)

/** Select matching plays, not the lifetime count or an overlapping row's date bounds. */
internal fun ScrobbleArchive.toHistoryGroup(startTime: Long, endTime: Long): ArchiveHistoryItem? {
    var count = 0
    var latest = Long.MIN_VALUE
    for (timestamp in ArchiveTimestampCodec.decompress(timestampsBlob)) {
        if (timestamp > endTime) break
        if (timestamp >= startTime) {
            count++
            latest = timestamp
        }
    }
    if (count == 0) return null
    return ArchiveHistoryItem(
        archiveId = id,
        timestamp = latest,
        trackTitle = trackTitle,
        artistName = artistName,
        albumName = albumName,
        albumArtUrl = albumArtUrl,
        playCount = count
    )
}

internal val groupedArchiveOrder =
    compareBy<ArchiveHistoryItem> { it.timestamp }.thenBy { it.archiveId }

internal class GroupedArchiveSelection(
    private val limit: Int,
    private val after: GroupedArchiveCursor?
) {
    init {
        require(limit in 1..1000)
    }
    private val retained = PriorityQueue<ArchiveHistoryItem>(limit + 1, groupedArchiveOrder)

    fun add(item: ArchiveHistoryItem) {
        if (after != null && (
                item.timestamp > after.timestamp ||
                    (item.timestamp == after.timestamp && item.archiveId >= after.id)
                )
        ) {
            return
        }
        retained.add(item)
        if (retained.size > limit + 1) retained.poll()
    }

    // The persisted last_scrobble is an upper bound for readable decoded plays
    // in canonical archive rows. Candidates are ordered by bound and ID, so
    // an equal bound can stop only when the candidate also loses the ID tie.
    fun canStop(nextUpperBound: Long, nextId: Long = Long.MAX_VALUE): Boolean {
        if (retained.size <= limit) return false
        val worst = checkNotNull(retained.peek())
        return nextUpperBound < worst.timestamp ||
            (nextUpperBound == worst.timestamp && nextId <= worst.archiveId)
    }

    fun result(maxId: Long): GroupedArchivePage = GroupedArchivePage(
        retained.sortedWith(groupedArchiveOrder.reversed()).take(limit),
        retained.size > limit,
        maxId
    )
}

internal suspend fun ScrobbleArchiveDao.loadGroupedArchivePage(
    query: String?,
    startTime: Long?,
    endTime: Long?,
    after: GroupedArchiveCursor? = null,
    maxId: Long? = null,
    limit: Int = 50,
    dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
): GroupedArchivePage = withContext(dispatcher) {
    val upperId = maxId ?: getMaxArchiveId()
    val start = startTime ?: Long.MIN_VALUE
    val end = endTime ?: Long.MAX_VALUE
    if (start > end) return@withContext GroupedArchivePage(emptyList(), false, upperId)
    val selection = GroupedArchiveSelection(limit, after)
    var beforeTimestamp: Long? = null
    var beforeId = Long.MAX_VALUE
    while (true) {
        currentCoroutineContext().ensureActive()
        val rows = getGroupedHistoryCandidates(
            start, end, upperId, beforeTimestamp, beforeId, query?.takeUnless { it.isBlank() }, 128,
            // First decoded play is a lower bound on every matching group's latest play.
            // Reject groups already above the cursor before materializing their blobs.
            afterTimestamp = after?.timestamp,
            afterId = after?.id ?: Long.MAX_VALUE
        )
        if (rows.isEmpty()) break
        for (row in rows) {
            currentCoroutineContext().ensureActive()
            if (selection.canStop(
                    row.lastScrobble,
                    row.id
                )
            ) {
                return@withContext selection.result(upperId)
            }
            row.toHistoryGroup(start, end)?.let(selection::add)
        }
        beforeTimestamp = rows.last().lastScrobble
        beforeId = rows.last().id
        if (rows.size < 128) break
    }
    selection.result(upperId)
}
