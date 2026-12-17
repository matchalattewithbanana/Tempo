package me.avinas.tempo.data.analytics

import java.io.InputStream

// A valid reduced signature fits well within this bound. Never allocate based on
// the file's size or scan unbounded data after a corrupted write.
private const val MAX_PENDING_BYTES = 256

/** Decode only a complete, privacy-validated two-line signature. IO failures propagate. */
internal fun readPendingCrash(input: InputStream, appVersion: String): Crash? {
    val buffer = ByteArray(MAX_PENDING_BYTES + 1)
    var length = 0
    while (length < buffer.size) {
        val read = input.read(buffer, length, buffer.size - length)
        if (read < 0) break
        if (read == 0) {
            val next = input.read()
            if (next < 0) break
            buffer[length++] = next.toByte()
        } else {
            length += read
        }
    }
    if (length > MAX_PENDING_BYTES) return null

    val lines = buffer.decodeToString(0, length).removeSuffix("\n").split('\n')
    if (lines.size != 2) return null
    return try {
        Crash(
            exceptionClass = lines[0].trim(),
            topFrame = lines[1].trim(),
            appVersion = appVersion
        )
    } catch (_: IllegalArgumentException) {
        null
    }
}
