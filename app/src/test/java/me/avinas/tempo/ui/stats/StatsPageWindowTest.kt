package me.avinas.tempo.ui.stats

import kotlinx.coroutines.test.runTest
import me.avinas.tempo.data.stats.PaginatedResult
import me.avinas.tempo.data.stats.TopTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StatsPageWindowTest {
    private fun track(id: Long) = TopTrack(
        trackId = id, title = "Track $id", artist = "Artist", album = null,
        albumArtUrl = null, playCount = 1, totalTimeMs = 10_000L,
        firstPlayed = 1L, lastPlayed = 2L
    )

    @Test
    fun refreshRetainsLoadedDepthAndDeduplicatesPageBoundaries() = runTest {
        val requested = mutableListOf<Int>()
        val window = loadStatsWindow(0, 2) { page ->
            requested += page
            PaginatedResult(
                items = listOf(track(page.toLong() + 1), track(page.toLong() + 2)),
                totalCount = 8,
                page = page,
                pageSize = 2,
                hasMore = true
            )
        }
        assertEquals(listOf(0, 1, 2), requested)
        assertEquals((1L..4L).toList(), window.items.map { (it as TopTrack).trackId })
        assertEquals(2, window.lastPage)
    }

    @Test
    fun refreshStopsWhenLibraryShrinks() = runTest {
        val requested = mutableListOf<Int>()
        val window = loadStatsWindow(0, 4) { page ->
            requested += page
            PaginatedResult(
                items = listOf(track(1)),
                totalCount = 1,
                page = page,
                pageSize = 2,
                hasMore = false
            )
        }
        assertEquals(listOf(0), requested)
        assertEquals(0, window.lastPage)
        assertFalse(window.hasMore)
    }
}
