package me.avinas.tempo.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryArchiveRefreshTest {
    private val item = ArchiveHistoryItem(
        archiveId = 1L,
        timestamp = 1234L,
        trackTitle = "Track",
        artistName = "Artist",
        albumName = null,
        albumArtUrl = null,
        playCount = 2,
    )
    private val state = HistoryUiState(archiveItems = listOf(item), hasMoreArchive = true)

    @Test
    fun passiveRefreshKeepsRowsButExplicitFilterLoadClearsThem() {
        val refreshing = state.beginArchiveLoad(retainItems = true)
        assertEquals(listOf(item), refreshing.archiveItems)
        assertTrue(refreshing.hasMoreArchive)
        assertTrue(refreshing.isLoadingArchive)
        val filtering = state.beginArchiveLoad(retainItems = false)
        assertTrue(filtering.archiveItems.isEmpty())
        assertFalse(filtering.hasMoreArchive)
    }

    @Test
    fun failedReplacementRetriesFirstPageRatherThanAppendingToOldRows() {
        val failure = state.copy(archiveLoadFailed = true, archiveRetryFromStart = true)
        assertFalse(failure.shouldAppendArchive())
        val retry = failure.beginArchiveLoad(retainItems = true)
        assertEquals(listOf(item), retry.archiveItems)
        assertFalse(retry.archiveLoadFailed)
        assertFalse(retry.archiveRetryFromStart)
        assertTrue(state.copy(archiveLoadFailed = true).shouldAppendArchive())
        assertFalse(HistoryUiState().shouldAppendArchive())
    }
}
