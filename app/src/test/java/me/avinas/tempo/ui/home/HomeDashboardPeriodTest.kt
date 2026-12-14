package me.avinas.tempo.ui.home

import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.data.stats.TopTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class HomeDashboardPeriodTest {
    @Test
    fun newPeriodDropsOldRankingsButKeepsIndependentCards() {
        val track = TopTrack(1L, "Song", "Artist", null, null, 1, 1000L, 0L, 0L)
        val artist = TopArtist(
            artist = "Artist",
            playCount = 1,
            totalTimeMs = 1000L,
            uniqueTracks = 1,
            firstPlayed = 0L,
            lastPlayed = 0L
        )
        val state = HomeUiState(
            hasLoadedTotals = true,
            hasData = true,
            loadFailed = true,
            totalListeningTimeMs = 1000L,
            topTrack = track,
            topArtist = artist,
            todayTopTrack = track,
            spotlightTopTrack = track,
            userName = "Listener"
        )
        val next = state.forDashboardPeriod(TimeRange.THIS_MONTH)
        assertEquals(TimeRange.THIS_MONTH, next.selectedTimeRange)
        assertFalse(next.hasLoadedTotals)
        assertFalse(next.hasData)
        assertFalse(next.loadFailed)
        assertEquals(0L, next.totalListeningTimeMs)
        assertNull(next.topTrack)
        assertNull(next.topArtist)
        assertEquals(track, next.todayTopTrack)
        assertEquals(track, next.spotlightTopTrack)
        assertEquals("Listener", next.userName)
    }
}
