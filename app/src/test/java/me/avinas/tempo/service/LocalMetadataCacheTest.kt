package me.avinas.tempo.service

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalMetadataCacheTest {
    @Test
    fun bitmapBytesBoundTheCacheAndLowMemoryTrimsIt() {
        val cache = LocalMetadataCache(maxBytes = 10_000) { true }
        val first = metadata()
        val second = metadata()
        assertTrue(cache.put(1, first))
        assertTrue(cache.put(2, second))
        assertNull(cache.get(1))
        assertFalse(requireNotNull(first.albumArtBitmap).isRecycled)
        assertNotNull(cache.get(2))
        cache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertNull(cache.get(2))
        assertFalse(requireNotNull(second.albumArtBitmap).isRecycled)
    }

    @Test
    fun artworkIsPersistedBeforeAnInsertionCanEvict() {
        lateinit var cache: LocalMetadataCache
        var writes = 0
        cache = LocalMetadataCache(maxBytes = 10_000) {
            if (writes++ == 1) assertNotNull(cache.get(1))
            true
        }
        assertTrue(cache.put(1, metadata()))
        assertTrue(cache.put(2, metadata()))
        assertNull(cache.get(1))
        assertNotNull(cache.get(2))
    }

    @Test
    fun failedArtworkPersistenceCannotEvictAnExistingEntry() {
        var canPersist = true
        val cache = LocalMetadataCache(maxBytes = 10_000) { canPersist }
        assertTrue(cache.put(1, metadata()))
        canPersist = false
        assertFalse(cache.put(2, metadata()))
        assertNotNull(cache.get(1))
        assertNull(cache.get(2))
    }

    @Test
    fun deferredFallbackKeepsUnpersistedBitmapAndUsesCommittedFileWhenAvailable() {
        val metadata = metadata()
        assertNotNull(metadata.forDeferredFallback(null).albumArtBitmap)
        val committed = metadata.forDeferredFallback("file:///art.jpg")
        assertNull(committed.albumArtBitmap)
        assertTrue(committed.getBestAlbumArtSource() == "file:///art.jpg")
        assertTrue(committed.hasRichMetadata())
    }

    private fun metadata() = LocalMediaMetadata(
        title = "Track",
        artist = "Artist",
        albumArtBitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
    )
}
