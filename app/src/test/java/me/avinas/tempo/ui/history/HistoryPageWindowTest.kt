package me.avinas.tempo.ui.history

import kotlinx.coroutines.test.runTest
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.data.stats.PaginatedResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HistoryPageWindowTest {
    private fun item(id: Long) = HistoryItem(
        id = id, track_id = id, timestamp = id, playDuration = 1234L,
        completionPercentage = 100, title = "Track $id", artist = "Artist",
        album = null, album_art_url = null
    )

    @Test
    fun refreshKeepsLoadedDepthAndDeduplicatesShiftingOffsets() = runTest {
        val result = loadHistoryWindow(2) { page ->
            PaginatedResult(
                items = listOf(item(page.toLong() + 1), item(page.toLong() + 2)),
                totalCount = 10,
                page = page,
                pageSize = 2,
                hasMore = true
            )
        }
        assertEquals(listOf(1L, 2L, 3L, 4L), result.items.map { it.id })
        assertEquals(2, result.lastPage)
        assertEquals(1234L * 4, result.items.sumOf { it.playDuration })
    }

    @Test
    fun smallerHistoryStopsAtLastAvailablePage() = runTest {
        val requested = mutableListOf<Int>()
        val result = loadHistoryWindow(4) { page ->
            requested += page
            PaginatedResult(
                items = listOf(item(1)),
                totalCount = 1,
                page = page,
                pageSize = 2,
                hasMore = false
            )
        }
        assertEquals(listOf(0), requested)
        assertEquals(0, result.lastPage)
        assertFalse(result.hasMore)
    }
}
