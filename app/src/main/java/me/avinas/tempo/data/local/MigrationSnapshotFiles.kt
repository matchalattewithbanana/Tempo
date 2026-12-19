package me.avinas.tempo.data.local

import android.system.Os
import android.system.OsConstants
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID

/** Raw file inspection and snapshot publication; never opens SQLite. */
internal object MigrationSnapshotFiles {
    data class Stamp(val size: Long, val modifiedAt: Long)

    fun currentCheckpointedVersion(file: File): Int? {
        if (listOf("-wal", "-journal").any { File(file.path + it).length() > 0L }) return null
        return try {
            val header = ByteArray(100)
            DataInputStream(file.inputStream()).use { it.readFully(header) }
            if (!header.copyOfRange(
                    0,
                    16
                ).contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))
            ) {
                return null
            }
            ByteBuffer.wrap(header).getInt(60).takeIf { it >= 0 }
        } catch (_: java.io.IOException) {
            null
        }
    }

    /**
     * Only a fully copied and checked file family receives a recovery-directory name.
     * Failed or interrupted copies remain distinguishable from recoverable snapshots.
     */
    fun publish(
        dbFile: File,
        targetVersion: Int,
        syncDirectory: (File) -> Unit = ::syncDirectory,
        syncFile: (FileOutputStream) -> Unit = { it.fd.sync() }
    ): File {
        val parent = requireNotNull(dbFile.parentFile)
        val name = "tempo-pre$targetVersion-${UUID.randomUUID()}"
        val staging = File(parent, ".$name.partial")
        val published = File(parent, name)
        check(staging.mkdir()) { "Unable to create migration snapshot staging directory" }
        try {
            fun inventory() = listOf("", "-wal", "-shm", "-journal")
                .map { File(parent, dbFile.name + it) }
                .filter { it.exists() }
                .associateWith { Stamp(it.length(), it.lastModified()) }

            val sources = inventory()
            check(dbFile in sources) { "Database disappeared before snapshot" }
            sources.forEach { (source, stamp) ->
                val target = File(staging, source.name)
                source.inputStream().use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                        syncFile(output)
                    }
                }
                check(target.length() == stamp.size) { "Incomplete migration snapshot" }
            }
            check(inventory() == sources) { "Database files changed during snapshot" }
            syncDirectory(staging)
            check(staging.renameTo(published)) { "Unable to publish migration snapshot" }
            syncDirectory(parent)
            return published
        } finally {
            // After successful rename this path no longer exists. Never remove the
            // completed backup, even if recording its preference marker later fails.
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun syncDirectory(directory: File) {
        val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(fd)
        } finally {
            Os.close(fd)
        }
    }
}
