package me.avinas.tempo.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRequestStateTest {
    @Test
    fun replacementResetsAllWindowsButRetainsArchiveSummaryAndMutationState() {
        val initial = HistoryUiState(
            isLoading = false,
            isLoadingMore = true,
            isRefreshing = true,
            isMarking = true,
            loadFailed = true,
            pageFailed = true,
            lastFmFailedPage = 3,
            page = 2,
            lastFmPage = 3,
            hasMoreArchive = true,
            archiveLoadFailed = true,
            hasArchiveData = true,
            archiveTrackCount = 12,
            archiveItems = listOf(
                ArchiveHistoryItem(1, 1, "Song", "Artist", null, null, 4)
            ),
            viewMode = HistoryViewMode.SEPARATED
        )
        assertFalse(initial.hasNoHistoryRows())
        val next = initial.copy(searchQuery = "new").beginHistoryRequest(searchPending = true)
        assertTrue(next.isLoading)
        assertTrue(next.searchPending)
        assertTrue(next.hasNoHistoryRows())
        assertFalse(next.isRefreshing)
        assertFalse(next.isLoadingMore)
        assertFalse(next.loadFailed)
        assertFalse(next.pageFailed)
        assertFalse(next.archiveLoadFailed)
        assertNull(next.lastFmFailedPage)
        assertEquals(0, next.page)
        assertEquals(0, next.lastFmPage)
        assertFalse(next.hasMore)
        assertFalse(next.hasMoreLastFm)
        assertFalse(next.hasMoreArchive)
        assertTrue(next.isMarking)
        assertTrue(next.hasArchiveData)
        assertEquals(12, next.archiveTrackCount)
        assertEquals("new", next.searchQuery)
        assertEquals(HistoryViewMode.SEPARATED, next.viewMode)
    }
}
