package me.avinas.tempo.ui.history

import kotlin.random.Random
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GroupedArchiveHistoryTest {
    private fun row(id: Long, times: List<Long>) = ScrobbleArchive(
        id = id, trackHash = "hash-$id", trackTitle = "Song $id", artistName = "Artist",
        artistNameNormalized = "artist", timestampsBlob = ArchiveTimestampCodec.compress(times),
        playCount = times.size, firstScrobble = times.first(), lastScrobble = times.last(),
        importId = 1L
    )

    @Test fun filtersActualPlaysRatherThanLifetimeTotals() {
        val archive = row(1, listOf(1000L, 3000L, 7000L))
        assertNull(archive.toHistoryGroup(4000L, 6000L))
        assertNull(archive.copy(timestampsBlob = byteArrayOf(1)).toHistoryGroup(0, 8000))
        val group = checkNotNull(archive.toHistoryGroup(1000, 3000))
        assertEquals(2, group.playCount)
        assertEquals(3000L, group.timestamp)
    }

    @Test fun boundedPagesMatchFullGroupedOrdering() {
        val random = Random(25)
        repeat(100) {
            val rows = List(220) { i ->
                row(i + 1L, List(random.nextInt(1, 12)) { random.nextLong(0, 100) * 1000 }.sorted())
            }.sortedWith(
                compareByDescending<ScrobbleArchive> {
                    it.lastScrobble
                }.thenByDescending { it.id }
            )
            val start = random.nextLong(0, 60) * 1000
            val end = start + random.nextLong(1, 40) * 1000
            val expected = rows.mapNotNull { it.toHistoryGroup(start, end) }
                .sortedWith(groupedArchiveOrder.reversed())
            val actual = mutableListOf<ArchiveHistoryItem>()
            var cursor: GroupedArchiveCursor? = null
            do {
                val selection = GroupedArchiveSelection(13, cursor)
                for (archive in rows) {
                    if (selection.canStop(archive.lastScrobble)) break
                    archive.toHistoryGroup(start, end)?.let(selection::add)
                }
                val page = selection.result(220L)
                actual.addAll(page.items)
                cursor =
                    page.items.lastOrNull()?.let {
                        GroupedArchiveCursor(it.timestamp, it.archiveId)
                    }
                if (!page.hasMore) break
                assertNotNull(cursor)
            } while (true)
            assertEquals(expected, actual)
        }
    }
}
