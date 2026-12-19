package me.avinas.tempo.data.local

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MigrationSnapshotFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun headerVersionIsReadWithoutOpeningDatabase() {
        val file = folder.newFile("tempo.db")
        val header = ByteArray(100)
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(header)
        ByteBuffer.wrap(header).putInt(60, 55)
        file.writeBytes(header)
        assertEquals(55, MigrationSnapshotFiles.currentCheckpointedVersion(file))
        File(file.path + "-wal").writeBytes(byteArrayOf(1))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
        File(file.path + "-wal").delete()
        File(file.path + "-journal").writeBytes(byteArrayOf(1))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
    }

    @Test
    fun truncatedOrNonSqliteHeaderIsUnknown() {
        val file = folder.newFile("invalid.db")
        file.writeBytes(ByteArray(12))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
        file.writeBytes(ByteArray(100))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
    }

    @Test
    fun completeFileFamilyIsPublishedWithoutChangingSources() {
        val db = folder.newFile("tempo.db")
        val sources = mapOf(
            db to byteArrayOf(1, 2, 3),
            File(db.path + "-wal") to byteArrayOf(4, 5),
            File(db.path + "-shm") to byteArrayOf(6),
            File(db.path + "-journal") to byteArrayOf(7, 8)
        )
        sources.forEach { (file, bytes) -> file.writeBytes(bytes) }
        val snapshot = MigrationSnapshotFiles.publish(db, 61, syncDirectory = {})

        assertTrue(snapshot.name.startsWith("tempo-pre61-"))
        assertEquals(
            sources.keys.map {
                it.name
            }.toSet(),
            snapshot.listFiles()!!.map { it.name }.toSet()
        )
        sources.forEach { (file, bytes) ->
            assertArrayEquals(bytes, file.readBytes())
            assertArrayEquals(bytes, File(snapshot, file.name).readBytes())
        }
        assertTrue(folder.root.listFiles()!!.none { it.name.endsWith(".partial") })
    }

    @Test
    fun missingDatabaseDoesNotPublishIncompleteBackup() {
        val db = File(folder.root, "missing.db")
        assertTrue(
            runCatching {
                MigrationSnapshotFiles.publish(db, 61, syncDirectory = {})
            }.isFailure
        )
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test
    fun syncsFilesThenStagingThenParentBeforeReturning() {
        val db = folder.newFile("tempo.db")
        db.writeBytes(byteArrayOf(1, 2))
        File(db.path + "-wal").writeBytes(byteArrayOf(3))
        val events = mutableListOf<String>()
        val snapshot = MigrationSnapshotFiles.publish(db, 61, syncDirectory = { directory ->
            if (directory == folder.root) {
                events += "parent"
                assertTrue(folder.root.listFiles()!!.any { it.name.startsWith("tempo-pre61-") })
                assertTrue(folder.root.listFiles()!!.none { it.name.endsWith(".partial") })
            } else {
                events += "staging"
                assertTrue(directory.name.endsWith(".partial"))
                assertEquals(setOf("tempo.db", "tempo.db-wal"), directory.list()!!.toSet())
                assertTrue(folder.root.listFiles()!!.none { it.name.startsWith("tempo-pre61-") })
            }
        }, syncFile = { output ->
            output.fd.sync()
            events += "file"
        })
        events += "returned"
        assertEquals(listOf("file", "file", "staging", "parent", "returned"), events)
        assertTrue(snapshot.exists())
    }

    @Test
    fun fileSyncFailureDoesNotPublishOrDeleteSources() {
        val db = folder.newFile("tempo.db")
        val bytes = byteArrayOf(1, 2, 3)
        db.writeBytes(bytes)
        val result = runCatching {
            MigrationSnapshotFiles.publish(
                db,
                61,
                syncDirectory = { error("unexpected directory sync") },
                syncFile = { throw IOException("file sync") }
            )
        }
        assertTrue(result.exceptionOrNull() is IOException)
        assertArrayEquals(bytes, db.readBytes())
        assertEquals(setOf(db.name), folder.root.list()!!.toSet())
    }

    @Test
    fun stagingSyncFailureDoesNotPublishOrDeleteSources() {
        val db = folder.newFile("tempo.db")
        val bytes = byteArrayOf(1, 2, 3)
        db.writeBytes(bytes)
        val result = runCatching {
            MigrationSnapshotFiles.publish(db, 61, syncDirectory = {
                throw IOException("staging sync")
            })
        }
        assertTrue(result.exceptionOrNull() is IOException)
        assertArrayEquals(bytes, db.readBytes())
        assertEquals(setOf(db.name), folder.root.list()!!.toSet())
    }

    @Test
    fun parentSyncFailureRetainsPublishedCopyAndSources() {
        val db = folder.newFile("tempo.db")
        val bytes = byteArrayOf(1, 2, 3)
        db.writeBytes(bytes)
        val result = runCatching {
            MigrationSnapshotFiles.publish(db, 61, syncDirectory = { directory ->
                if (directory == folder.root) throw IOException("parent sync")
            })
        }
        assertTrue(result.exceptionOrNull() is IOException)
        val snapshot = folder.root.listFiles()!!.single { it.name.startsWith("tempo-pre61-") }
        assertArrayEquals(bytes, db.readBytes())
        assertArrayEquals(bytes, File(snapshot, db.name).readBytes())
        assertTrue(folder.root.listFiles()!!.none { it.name.endsWith(".partial") })
    }

    @Test
    fun subsequentSnapshotDoesNotOverwriteExistingRecoveryCopy() {
        val db = folder.newFile("tempo.db")
        db.writeBytes(byteArrayOf(1))
        val first = MigrationSnapshotFiles.publish(db, 61, syncDirectory = {})
        db.writeBytes(byteArrayOf(2))
        val second = MigrationSnapshotFiles.publish(db, 61, syncDirectory = {})

        assertTrue(first != second)
        assertArrayEquals(byteArrayOf(1), File(first, db.name).readBytes())
        assertArrayEquals(byteArrayOf(2), File(second, db.name).readBytes())
    }
}
