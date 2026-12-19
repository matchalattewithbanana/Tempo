package me.avinas.tempo.worker

import java.io.File
import java.net.URI
import me.avinas.tempo.utils.ImageUrlHostAllowlist

/** Pure policy for bounded, immutable background cache work. */
internal object RestoreCachePlan {
    const val MAX_URLS = 200
    private const val MAX_URL_LENGTH = 2000

    // WorkManager Data permits 10 KiB. Three bytes per UTF-16 code unit plus
    // per-string overhead is conservative for both UTF-8 and modified UTF-8.
    const val BATCH_BYTE_BUDGET = 7000

    fun eligible(urls: Iterable<String>): List<String> = urls.asSequence()
        .filter(::allowed)
        .distinct()
        .take(MAX_URLS)
        .toList()

    internal fun byteCost(url: String): Int = url.length * 3 + 16

    fun batches(urls: Iterable<String>): List<List<String>> {
        val result = mutableListOf<List<String>>()
        var batch = mutableListOf<String>()
        var cost = 0
        for (url in eligible(urls)) {
            val next = byteCost(url)
            if (cost + next > BATCH_BYTE_BUDGET) {
                result.add(batch)
                batch = mutableListOf()
                cost = 0
            }
            batch.add(url)
            cost += next
        }
        if (batch.isNotEmpty()) result.add(batch)
        return result
    }

    private fun allowed(url: String): Boolean {
        if (url.isEmpty() || url.length > MAX_URL_LENGTH ||
            url.any { it.isWhitespace() || it.isISOControl() }
        ) {
            return false
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return false
        if (uri.host == null || uri.rawUserInfo != null ||
            uri.rawAuthority.endsWith(":")
        ) {
            return false
        }
        if (uri.port != -1 && uri.port != (if (scheme == "https") 443 else 80)) return false
        return ImageUrlHostAllowlist.isAllowed(url)
    }
}

/** Compatibility for old queued jobs; never read a caller-supplied arbitrary file. */
internal fun readLegacyRestoreCacheUrls(cacheDir: File, path: String?): List<String> {
    if (path == null) return emptyList()
    return try {
        val expected = File(cacheDir.canonicalFile, "restore_image_cache_urls.txt")
        val file = File(path).canonicalFile
        if (file != expected || !file.isFile || file.length() > 1024L * 1024L) return emptyList()
        file.bufferedReader().useLines { lines -> RestoreCachePlan.eligible(lines.asIterable()) }
    } catch (_: Exception) {
        emptyList()
    }
}
