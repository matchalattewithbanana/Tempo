package me.avinas.tempo.worker

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoreCachePlanTest {
    @Test fun filtersDeduplicatesAndCapsInStableOrder() {
        val eligible = (0..299).map { "https://i.scdn.co/image/$it" }
        val rejected = listOf(
            "https://evil.test/x",
            "https://evil.test@i.scdn.co/x",
            "https://i.scdn.co:1234/x",
            "https://i.scdn.co:/x",
            "https://i.scdn.co/a\nb",
            "file:///secret",
            "https://i.scdn.co/" + "a".repeat(3000)
        )
        assertEquals(
            eligible.take(200),
            RestoreCachePlan.eligible(
                rejected + eligible.flatMap {
                    listOf(it, it)
                }
            )
        )
    }

    @Test fun batchesKeepEveryEligibleUrlWithinConservativeDataBudget() {
        val urls = (0..199).map { "https://i.scdn.co/$it/" + "a".repeat(it * 9) }
        val batches = RestoreCachePlan.batches(urls)
        assertEquals(urls, batches.flatten())
        assertTrue(
            batches.all {
                it.isNotEmpty() &&
                    it.sumOf(RestoreCachePlan::byteCost) <= RestoreCachePlan.BATCH_BYTE_BUDGET
            }
        )
        assertTrue(RestoreCachePlan.batches(emptyList()).isEmpty())
    }

    @Test fun legacyFileReaderAcceptsOnlyItsOwnBoundedFile() {
        val root = Files.createTempDirectory("cache-plan").toFile()
        try {
            val other = File(root, "unrelated.txt").apply { writeText("https://i.scdn.co/a") }
            val legacy = File(root, "restore_image_cache_urls.txt").apply {
                writeText("https://i.scdn.co/a\nhttps://evil.test/b\nhttps://i.scdn.co/a")
            }
            assertEquals(
                listOf("https://i.scdn.co/a"),
                readLegacyRestoreCacheUrls(root, legacy.path)
            )
            assertTrue(readLegacyRestoreCacheUrls(root, other.path).isEmpty())
            legacy.writeText("x".repeat(1024 * 1024 + 1))
            assertTrue(readLegacyRestoreCacheUrls(root, legacy.path).isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
