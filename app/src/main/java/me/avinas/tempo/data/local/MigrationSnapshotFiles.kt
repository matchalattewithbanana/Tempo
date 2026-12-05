package me.avinas.tempo.data.local

import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer

/** Header-only inspection: never opens SQLite or checkpoints the database. */
internal object MigrationSnapshotFiles {
    data class Stamp(val size: Long, val modifiedAt: Long)

    fun currentCheckpointedVersion(file: File): Int? {
        if (listOf("-wal", "-journal").any { File(file.path + it).length() > 0L }) return null
        return try {
            val header = ByteArray(100)
            DataInputStream(file.inputStream()).use { it.readFully(header) }
            if (!header.copyOfRange(0, 16).contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))) {
                return null
            }
            ByteBuffer.wrap(header).getInt(60).takeIf { it >= 0 }
        } catch (_: java.io.IOException) {
            null
        }
    }
}
