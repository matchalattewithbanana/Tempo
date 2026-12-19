package me.avinas.tempo.data.importexport

/** Import-local LRU: preserves hot resolutions without retaining an entire history. */
internal fun <K, V> boundedImportCache(maxEntries: Int): MutableMap<K, V> {
    require(maxEntries > 0)
    return object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
            size > maxEntries
    }
}
