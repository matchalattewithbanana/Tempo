package me.avinas.tempo.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationSnapshotFilesDeviceTest {
    @Test
    fun publishesUsingRealDirectorySync() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val directory = Files.createTempDirectory(
            cache.toPath(),
            "migration-snapshot-test-"
        ).toFile()
        try {
            val db = File(directory, "tempo.db")
            val wal = File(directory, "tempo.db-wal")
            val dbBytes = byteArrayOf(1, 2, 3)
            val walBytes = byteArrayOf(4, 5)
            db.writeBytes(dbBytes)
            wal.writeBytes(walBytes)

            val snapshot = MigrationSnapshotFiles.publish(db, 61)

            assertTrue(snapshot.name.startsWith("tempo-pre61-"))
            assertEquals(setOf(db.name, wal.name), snapshot.list()!!.toSet())
            assertArrayEquals(dbBytes, db.readBytes())
            assertArrayEquals(walBytes, wal.readBytes())
            assertArrayEquals(dbBytes, File(snapshot, db.name).readBytes())
            assertArrayEquals(walBytes, File(snapshot, wal.name).readBytes())
            assertTrue(directory.listFiles()!!.none { it.name.endsWith(".partial") })
        } finally {
            directory.deleteRecursively()
        }
    }
}
