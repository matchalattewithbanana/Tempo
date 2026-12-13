package me.avinas.tempo.data.local

/**
 * Sorted multiset union: retain the larger occurrence count at each timestamp.
 * Reimporting overlapping data is idempotent, while repeated stored timestamps
 * (including collisions caused by the legacy codec) are never collapsed to one.
 */
internal fun mergeArchiveTimestamps(existing: List<Long>, incoming: List<Long>): List<Long> {
    val merged = ArrayList<Long>(maxOf(existing.size, incoming.size))
    val left = existing.iterator()
    val right = incoming.iterator()
    var a = if (left.hasNext()) left.next() else null
    var b = if (right.hasNext()) right.next() else null
    while (a != null && b != null) {
        when {
            a < b -> {
                merged.add(a)
                a = if (left.hasNext()) left.next() else null
            }
            b < a -> {
                merged.add(b)
                b = if (right.hasNext()) right.next() else null
            }
            else -> {
                merged.add(a)
                a = if (left.hasNext()) left.next() else null
                b = if (right.hasNext()) right.next() else null
            }
        }
    }
    if (a != null) merged.add(a)
    while (left.hasNext()) merged.add(left.next())
    if (b != null) merged.add(b)
    while (right.hasNext()) merged.add(right.next())
    return merged
}
