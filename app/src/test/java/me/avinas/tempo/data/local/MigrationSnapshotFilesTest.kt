package me.avinas.tempo.data.local

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MigrationSnapshotFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun headerVersionIsReadWithoutOpeningDatabase() {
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

    @Test fun truncatedOrNonSqliteHeaderIsUnknown() {
        val file = folder.newFile("invalid.db")
        file.writeBytes(ByteArray(12))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
        file.writeBytes(ByteArray(100))
        assertNull(MigrationSnapshotFiles.currentCheckpointedVersion(file))
    }
}
