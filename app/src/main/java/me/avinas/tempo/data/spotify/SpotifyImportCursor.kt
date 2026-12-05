package me.avinas.tempo.data.spotify

/** Room retains the raw value for compare-and-set. Only its owner may use the timestamp. */
internal object SpotifyImportCursor {
    fun read(stored: String?, owner: String): Long? =
        stored?.takeIf { it.substringBefore(':', "") == owner }
            ?.substringAfter(':')?.toLongOrNull()?.takeIf { it > 0L }

    fun encode(owner: String, timestamp: Long): String = "$owner:$timestamp"
}
