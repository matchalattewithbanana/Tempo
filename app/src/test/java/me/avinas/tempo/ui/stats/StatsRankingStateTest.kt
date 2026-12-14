package me.avinas.tempo.ui.stats

import me.avinas.tempo.data.stats.TopTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsRankingStateTest {
    private val loaded = StatsUiState(
        isLoading = false,
        items = listOf(TopTrack(1L, "Track", "Artist", null, null, 1, 1000L, 0L, 0L)),
        page = 2,
        hasMore = true,
        error = "Previous request failed"
    )

    @Test
    fun replacementClearsOldRowsErrorsAndPaginationImmediately() {
        val state = loaded.copy(searchQuery = "new query").beginRankingRequest()
        assertTrue(state.isLoading)
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoadingMore)
        assertFalse(state.hasMore)
        assertTrue(state.items.isEmpty())
        assertNull(state.error)
        assertEquals(0, state.page)
        assertEquals("new query", state.searchQuery)
    }

    @Test
    fun refreshRetainsTheLoadedWindowAndClearsStaleError() {
        val state = loaded.copy(isLoadingMore = true).beginRankingRefresh()
        assertTrue(state.isRefreshing)
        assertFalse(state.isLoading)
        assertFalse(state.isLoadingMore)
        assertEquals(loaded.items, state.items)
        assertEquals(2, state.page)
        assertNull(state.error)
    }

    @Test
    fun emptyRefreshUsesInitialLoadingInsteadOfFalseEmptyState() {
        val state = loaded.copy(items = emptyList()).beginRankingRefresh()
        assertTrue(state.isLoading)
        assertFalse(state.isRefreshing)
        assertFalse(state.hasMore)
        assertNull(state.error)
    }
}
