package me.avinas.tempo.ui.stats

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.stats.PaginatedResult
import me.avinas.tempo.data.stats.StatItem
import me.avinas.tempo.data.stats.TopAlbum
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.data.stats.TopTrack

internal data class StatsPageWindow(
    val items: List<StatItem>,
    val lastPage: Int,
    val hasMore: Boolean,
)

/** Refresh the already browsed prefix, not just page zero. Stop at the actual end. */
internal suspend fun loadStatsWindow(
    firstPage: Int,
    lastPage: Int,
    fetch: suspend (Int) -> PaginatedResult<out StatItem>,
): StatsPageWindow {
    require(firstPage >= 0 && lastPage >= firstPage)
    val items = mutableListOf<StatItem>()
    var loadedPage = firstPage
    var hasMore = false
    for (page in firstPage..lastPage) {
        currentCoroutineContext().ensureActive()
        val result = fetch(page)
        loadedPage = page
        items.addAll(result.items)
        hasMore = result.hasMore && result.items.isNotEmpty()
        if (!hasMore) break
    }
    return StatsPageWindow(items.distinctBy(::statsItemKey), loadedPage, hasMore)
}

internal fun statsItemKey(item: StatItem): Any = when (item) {
    is TopTrack -> Pair("track", item.trackId)
    is TopArtist -> Pair("artist", item.artistId ?: item.artist)
    is TopAlbum -> Triple("album", item.album, item.artist)
}
