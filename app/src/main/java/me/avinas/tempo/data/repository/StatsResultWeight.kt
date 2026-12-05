package me.avinas.tempo.data.repository

import me.avinas.tempo.data.stats.PaginatedResult

/**
 * Cheap row-equivalent retention cost, not a byte measurement. Large list/map
 * results consume more budget than scalar metrics; oversized results are
 * returned to callers without retention. Refine the model using heap traces.
 */
internal fun estimateStatsResultWeight(value: Any?): Int = when (value) {
    is PaginatedResult<*> -> value.items.size.coerceAtLeast(1)
    is Collection<*> -> value.size.coerceAtLeast(1)
    is Map<*, *> -> value.size.coerceAtLeast(1)
    is Array<*> -> value.size.coerceAtLeast(1)
    else -> 1
}
