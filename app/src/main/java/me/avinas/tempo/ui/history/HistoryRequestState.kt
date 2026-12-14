package me.avinas.tempo.ui.history

internal fun HistoryUiState.hasNoHistoryRows(): Boolean =
    rawItems.isEmpty() && lastFmItems.isEmpty() && archiveItems.isEmpty()

/** Search, range and mode changes replace all three history windows atomically. */
internal fun HistoryUiState.beginHistoryRequest(searchPending: Boolean = false): HistoryUiState =
    copy(
        isLoading = true,
        isLoadingMore = false,
        isRefreshing = false,
        isLoadingMoreLastFm = false,
        isLoadingArchive = false,
        searchPending = searchPending,
        loadFailed = false,
        pageFailed = false,
        lastFmFailedPage = null,
        archiveLoadFailed = false,
        rawItems = emptyList(),
        groupedItems = emptyMap(),
        page = 0,
        hasMore = false,
        lastFmItems = emptyList(),
        lastFmGroupedItems = emptyMap(),
        lastFmPage = 0,
        hasMoreLastFm = false,
        archiveItems = emptyList(),
        hasMoreArchive = false
    )
