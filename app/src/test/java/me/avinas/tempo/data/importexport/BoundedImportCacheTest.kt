package me.avinas.tempo.data.importexport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedImportCacheTest {
    @Test fun evictsLeastRecentlyUsedRatherThanClearingHotEntries() {
        val cache = boundedImportCache<String, Long>(2)
        cache["a"] = 1L
        cache["b"] = 2L
        assertEquals(1L, cache["a"])
        cache["c"] = 3L
        assertNull(cache["b"])
        assertEquals(1L, cache["a"])
        assertEquals(3L, cache["c"])
        assertEquals(2, cache.size)
    }

    @Test fun largeImportStaysWithinCap() {
        val cache = boundedImportCache<Int, Int>(50_000)
        repeat(200_000) {
            cache[it] = it
            assertTrue(cache.size <= 50_000)
        }
        assertEquals(50_000, cache.size)
        assertNull(cache[149_999])
        assertEquals(199_999, cache[199_999])
    }
}
