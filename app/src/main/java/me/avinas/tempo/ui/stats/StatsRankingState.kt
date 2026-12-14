package me.avinas.tempo.ui.stats

/**
 * A replacement request owns a new ranking identity. Old rows and errors must not
 * be shown under its filters, even while a search query is being debounced.
 * Period totals belong to the selected range and are managed separately.
 */
internal fun StatsUiState.beginRankingRequest(): StatsUiState = copy(
    isLoading = true,
    isLoadingMore = false,
    isRefreshing = false,
    error = null,
    items = emptyList(),
    page = 0,
    hasMore = false
)

/** Keep a successfully displayed window during refresh; an empty window loads afresh. */
internal fun StatsUiState.beginRankingRefresh(): StatsUiState =
    if (items.isEmpty()) {
        beginRankingRequest()
    } else {
        copy(
            isLoading = false,
            isLoadingMore = false,
            isRefreshing = true,
            error = null
        )
    }
