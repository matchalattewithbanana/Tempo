package me.avinas.tempo.ui.home

import me.avinas.tempo.data.stats.TimeRange

/** Reset only period-owned content. Today, Spotlight and identity have independent scopes. */
internal fun HomeUiState.forDashboardPeriod(timeRange: TimeRange): HomeUiState = copy(
    selectedTimeRange = timeRange,
    hasLoadedTotals = false,
    hasData = false,
    loadFailed = false,
    totalListeningTimeMs = 0L,
    periodComparison = null,
    dailyListening = emptyList(),
    chartLabels = emptyList(),
    dailyAvgMs = 0L,
    activeDaysCount = 0,
    totalDaysCount = 0,
    peakDayMs = 0L,
    topTrack = null,
    topArtist = null,
    insights = emptyList()
)
