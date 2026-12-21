package me.avinas.tempo.data.importexport

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Canonical limits and path rules for Tempo backup ZIPs. */
internal object BackupArchivePolicy {
    const val IMAGES_DIR = "images/"
    const val MAX_BUNDLED_IMAGE_BYTES = 10L * 1024L * 1024L
    const val MAX_TOTAL_IMAGE_BYTES = 50L * 1024L * 1024L
    const val MAX_IMAGE_ENTRIES = 20_000
    const val MAX_DATA_JSON_BYTES = 1024L * 1024L * 1024L
    const val MAX_IMPORTED_EVENTS = 5_000_000
    const val MAX_IMPORT_BATCHES = 100_000
    const val MAX_OBSERVATIONS_PER_EVENT = 256
    const val MAX_IMPORTED_OBSERVATIONS = 5_000_000
    const val MAX_IMPORTED_ARCHIVE_ROWS = 2_000_000

    /** Enforce the same decompressed budget on export and import, including file growth during copy. */
    fun copyArtwork(
        input: InputStream,
        output: OutputStream,
        remainingTotalBytes: Long,
        checkCancelled: () -> Unit = {}
    ): Long {
        val limit = minOf(MAX_BUNDLED_IMAGE_BYTES, remainingTotalBytes)
        if (limit < 0L) throw IOException("Backup artwork size limit exceeded")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var written = 0L
        while (true) {
            checkCancelled()
            val read = input.read(buffer)
            if (read < 0) return written
            if (read.toLong() > limit - written) {
                throw IOException(
                    "Backup artwork exceeds the supported image size limit. Turn off Include local images or reduce artwork sizes."
                )
            }
            output.write(buffer, 0, read)
            written += read
        }
    }

    fun sanitizeBundledImageName(bundledName: String): String? {
        val candidate = bundledName.trim()
        if (candidate.isBlank() || candidate.length > 128) return null
        if (
            candidate.contains('/') ||
            candidate.contains('\\') ||
            candidate == "." ||
            candidate == ".." ||
            candidate.contains("..")
        ) {
            return null
        }
        return candidate
    }
}
