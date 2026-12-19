package me.avinas.tempo.ui.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GroupedArchiveHistoryIntegrationTest {
    @Test fun cursorPrunesNewerSingletonsButKeepsLossyLegacyBounds() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            fun row(i: Int, times: List<Long>) = ScrobbleArchive(
                trackHash = "cursor-$i", trackTitle = "Song $i", artistName = "Artist",
                artistNameNormalized = "artist",
                timestampsBlob = ArchiveTimestampCodec.compress(
                    times
                ),
                playCount = times.size,
                firstScrobble = times.first(),
                lastScrobble = times.last(),
                importId = 1L
            )
            val legacy = row(0, listOf(1000L, 2900L)).copy(
                timestampsBlob = java.nio.ByteBuffer.allocate(
                    16
                ).putLong(1000L).putInt(2).putInt(1).array()
            )
            val ids = dao.insertAllBatched(
                listOf(legacy, row(1, listOf(2000L))) +
                    List(300) { row(it + 2, listOf(4000L + it)) }
            )
            val cursor = GroupedArchiveCursor(2000L, ids[1])
            val candidates = dao.getGroupedHistoryCandidates(
                Long.MIN_VALUE, Long.MAX_VALUE,
                dao.getMaxArchiveId(), null, Long.MAX_VALUE, null, 128, cursor.timestamp, cursor.id
            )
            assertEquals(listOf(ids[0]), candidates.map { it.id })
            val page = dao.loadGroupedArchivePage(null, null, null, cursor, limit = 50)
            assertEquals(listOf(ids[0]), page.items.map { it.archiveId })
            assertEquals(2000L, page.items.single().timestamp)
            assertFalse(page.hasMore)
            assertEquals(302, dao.getArchiveSummary().tracks)
            assertEquals(303L, dao.getArchiveSummary().plays)
        } finally {
            db.close()
        }
    }

    @Test fun paginatesMatchingGroupsAndExcludesDateGaps() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            fun row(i: Int, times: List<Long>, album: String = "Selected") = ScrobbleArchive(
                trackHash = "group-$i", trackTitle = "Song $i", artistName = "Artist",
                artistNameNormalized = "artist", albumName = album,
                timestampsBlob = ArchiveTimestampCodec.compress(times), playCount = times.size,
                firstScrobble = times.first(), lastScrobble = times.last(), importId = 1L
            )
            val ids = dao.insertAllBatched(
                List(170) { i ->
                    row(i, listOf(1000L, 3000L, 7000L))
                } + List(150) { i ->
                    row(1000 + i, listOf(1000L, 7000L))
                } + row(9999, listOf(3000L), "Other")
            )
            val matching = ids.take(170).sortedDescending()
            val actual = mutableListOf<ArchiveHistoryItem>()
            var cursor: GroupedArchiveCursor? = null
            var maxId: Long? = null
            var pages = 0
            do {
                val page = dao.loadGroupedArchivePage("Selected", 2000, 4000, cursor, maxId, 50)
                maxId = page.maxId
                actual.addAll(page.items)
                cursor =
                    page.items.lastOrNull()?.let {
                        GroupedArchiveCursor(it.timestamp, it.archiveId)
                    }
                assertTrue(++pages <= 4)
                if (pages == 1) {
                    // A new row after the high-water boundary is excluded until refresh.
                    dao.insert(row(10000, listOf(4000L)))
                }
                if (!page.hasMore) break
                assertNotNull(cursor)
            } while (true)
            assertEquals(matching, actual.map { it.archiveId })
            assertTrue(actual.all { it.playCount == 1 && it.timestamp == 3000L })
            assertEquals(4, pages)
        } finally {
            db.close()
        }
    }
}
