package me.avinas.tempo.data.repository

import java.security.MessageDigest

/** Distinguish null, empty and literal queries without delimiter ambiguity. */
internal object StatsCacheKeyParts {
    fun text(value: String?): String = if (value == null) "null" else "${value.length}:$value"

    // SQLite LIKE is ASCII-case-insensitive by default, not Unicode-case-insensitive.
    // Keep the original query bytes in the key rather than merging distinct SQL
    // results (for example É and é). The caller passes the same trimmed string to SQL.
    fun rankingSearch(query: String): String = text(query)

    // A 32-bit List.hashCode is not an identity. Hash length-prefixed UTF-8
    // names with SHA-256 so large requests do not retain large cache keys.
    fun names(values: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (value in values) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            val length = bytes.size
            digest.update(
                byteArrayOf(
                    (length ushr 24).toByte(),
                    (length ushr 16).toByte(),
                    (length ushr 8).toByte(),
                    length.toByte()
                )
            )
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
