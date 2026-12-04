package me.avinas.tempo.ui.home

/** Each section replaces only the fields it owns, preserving unrelated live UI state. */
internal fun HomeUiState.withDashboardSection(section: HomeDashboardLoader.Section): HomeUiState =
    when (section) {
        is HomeDashboardLoader.Section.Totals -> copy(
            totalListeningTimeMs = section.value.totalTimeMs,
            hasData = section.value.playCount > 0,
            loadFailed = false,
        )
        is HomeDashboardLoader.Section.Summary -> copy(
            periodComparison = section.comparison,
            dailyListening = section.dailyListening,
            chartLabels = section.chartLabels,
            dailyAvgMs = section.dailyAverageMs,
            activeDaysCount = section.activeDaysCount,
            totalDaysCount = section.totalDaysCount,
            peakDayMs = section.peakDayMs,
        )
        is HomeDashboardLoader.Section.Identity -> copy(
            userName = section.userName,
            profileImagePath = section.profileImagePath,
            isNewUser = section.isNewUser,
            isGamificationEnabled = section.isGamificationEnabled,
        )
        is HomeDashboardLoader.Section.Today -> copy(
            todayOverview = section.overview,
            todayTopTrack = section.topTrack,
            todayTopArtist = section.topArtist,
            todayTopTracks = listOfNotNull(section.topTrack),
            todayTopArtists = listOfNotNull(section.topArtist),
            todayHourlyDistribution = section.hourlyDistribution,
            todayPeriodComparison = section.comparison,
        )
        is HomeDashboardLoader.Section.Highlights -> copy(
            topTrack = section.topTrack,
            topArtist = section.topArtist,
            spotlightTopTrack = section.spotlightTopTrack,
            audioFeatures = section.audioFeatures,
        )
        is HomeDashboardLoader.Section.Insights -> copy(insights = section.items)
    }
