package me.avinas.tempo.ui.history

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.data.stats.PaginatedResult

internal data class HistoryPageWindow(
    val items: List<HistoryItem>,
    val lastPage: Int,
    val hasMore: Boolean,
)

internal suspend fun loadHistoryWindow(
    lastPage: Int,
    fetch: suspend (Int) -> PaginatedResult<HistoryItem>,
): HistoryPageWindow {
    require(lastPage >= 0)
    val items = mutableListOf<HistoryItem>()
    var loadedPage = 0
    var hasMore = false
    for (page in 0..lastPage) {
        currentCoroutineContext().ensureActive()
        val result = fetch(page)
        loadedPage = page
        items.addAll(result.items)
        hasMore = result.hasMore && result.items.isNotEmpty()
        if (!hasMore) break
    }
    return HistoryPageWindow(items.distinctBy { it.id }, loadedPage, hasMore)
}
