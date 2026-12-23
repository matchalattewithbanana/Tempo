package me.avinas.tempo.service

import android.content.ComponentCallbacks2
import android.util.LruCache

/** Bitmap-bearing entries are eligible for eviction only after local artwork is durable. */
internal class LocalMetadataCache(
    maxBytes: Int = 8 * 1024 * 1024,
    private val persistArtwork: (LocalMediaMetadata) -> Boolean
) {
    private data class Entry(val metadata: LocalMediaMetadata, val sizeBytes: Int)

    private val cache = object : LruCache<Long, Entry>(maxBytes) {
        override fun sizeOf(key: Long, value: Entry): Int = value.sizeBytes
    }

    fun get(trackId: Long): LocalMediaMetadata? = cache.get(trackId)?.metadata

    fun put(trackId: Long, metadata: LocalMediaMetadata): Boolean {
        if (metadata.albumArtBitmap != null && !persistArtwork(metadata)) return false
        val bitmapBytes = try {
            metadata.albumArtBitmap?.allocationByteCount?.toLong() ?: 0L
        } catch (_: IllegalStateException) {
            return false
        }
        val size = (bitmapBytes + ENTRY_OVERHEAD_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        cache.put(trackId, Entry(metadata, size))
        return true
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) cache.evictAll()
    }

    private companion object {
        const val ENTRY_OVERHEAD_BYTES = 1024L
    }
}

/** Release a deferred coroutine's bitmap only after its file was committed. */
internal fun LocalMediaMetadata.forDeferredFallback(localArtUrl: String?): LocalMediaMetadata =
    if (localArtUrl == null) this else copy(albumArtBitmap = null, albumArtUri = localArtUrl)
