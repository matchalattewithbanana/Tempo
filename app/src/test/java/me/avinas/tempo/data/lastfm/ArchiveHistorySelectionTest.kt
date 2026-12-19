package me.avinas.tempo.data.lastfm

import kotlin.random.Random
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveHistorySelectionTest {
    private fun row(id: Long, times: List<Long>) = ScrobbleArchive(
        id = id, trackHash = "hash-$id", trackTitle = "Song $id", artistName = "Artist",
        artistNameNormalized = "artist", timestampsBlob = ArchiveTimestampCodec.compress(times),
        playCount = times.size, firstScrobble = times.firstOrNull() ?: 0L,
        lastScrobble = times.lastOrNull() ?: 0L, importId = 1L
    )

    @Test fun newestPlayIsNotDisplacedByLifetimePopularity() {
        val selection = ArchiveHistorySelection(0, 100_000, 2)
        selection.add(row(1, (1L..90L).map { it * 1000 }))
        selection.add(row(2, listOf(95_000)))
        assertEquals(
            listOf(95_000L to 2L, 90_000L to 1L),
            selection.result().map { it.timestamp to it.archiveId }
        )
    }

    @Test fun boundedSelectionMatchesFullExpansionAndSort() {
        val random = Random(43)
        repeat(1000) {
            val rows = List(random.nextInt(1, 150)) { i ->
                row(
                    i.toLong() + 1,
                    List(random.nextInt(0, 100)) {
                        random.nextLong(0, 100) * 1000
                    }.sorted()
                )
            }.shuffled(random)
            val start = random.nextLong(-10, 100) * 1000
            val end = start + random.nextLong(0, 100) * 1000
            val limit = random.nextInt(1, 150)
            val selection = ArchiveHistorySelection(start, end, limit)
            rows.forEach(selection::add)
            val expected = rows.flatMap { archive ->
                ArchiveTimestampCodec.decompress(archive.timestampsBlob)
                    .filter { it in start..end }.map { it to archive.id }
            }.sortedWith(
                compareByDescending<Pair<Long, Long>> { it.first }
                    .thenByDescending { it.second }
            ).take(limit)
            assertEquals(expected, selection.result().map { it.timestamp to it.archiveId })
        }
    }
}
