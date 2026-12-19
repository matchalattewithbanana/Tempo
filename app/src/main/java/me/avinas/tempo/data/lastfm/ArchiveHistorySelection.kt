package me.avinas.tempo.data.lastfm

import java.util.PriorityQueue
import me.avinas.tempo.data.lastfm.LastFmImportService.ArchiveHistoryItem
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive

/** Keep only the newest requested plays, independent of archive-row order. */
internal class ArchiveHistorySelection(
    private val startTime: Long,
    private val endTime: Long,
    private val limit: Int
) {
    init {
        require(limit > 0)
    }
    private val order = compareBy<ArchiveHistoryItem> { it.timestamp }.thenBy { it.archiveId }
    private val newest = PriorityQueue(minOf(limit, 256), order)

    fun add(archive: ScrobbleArchive) {
        val timestamps = ArchiveTimestampCodec.decompress(archive.timestampsBlob)
        // The codec guarantees ascending timestamps. Walk backwards and stop as
        // soon as even the current play cannot improve the retained result.
        for (index in timestamps.indices.reversed()) {
            val timestamp = timestamps[index]
            if (timestamp > endTime) continue
            if (timestamp < startTime) break
            val oldest = newest.peek()
            if (newest.size == limit && oldest != null &&
                (
                    timestamp < oldest.timestamp ||
                        (timestamp == oldest.timestamp && archive.id <= oldest.archiveId)
                    )
            ) {
                break
            }
            if (newest.size == limit) newest.poll()
            newest.add(
                ArchiveHistoryItem(
                    archiveId = archive.id,
                    trackTitle = archive.trackTitle,
                    artistName = archive.artistName,
                    albumName = archive.albumName,
                    timestamp = timestamp,
                    albumArtUrl = archive.albumArtUrl
                )
            )
        }
    }

    fun result(): List<ArchiveHistoryItem> = newest.sortedWith(order.reversed())
}
