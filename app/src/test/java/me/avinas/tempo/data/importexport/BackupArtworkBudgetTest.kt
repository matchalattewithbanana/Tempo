package me.avinas.tempo.data.importexport

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArtworkBudgetTest {
    @Test fun exactLimitAndEmptyEntrySucceed() {
        val bytes = ByteArray(9) { it.toByte() }
        val output = ByteArrayOutputStream()
        assertEquals(9L, BackupArchivePolicy.copyArtwork(bytes.inputStream(), output, 9L))
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(0L, BackupArchivePolicy.copyArtwork(byteArrayOf().inputStream(), output, 0L))
    }

    @Test fun rejectsTotalAndPerImageOverrunDuringCopy() {
        val output = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            BackupArchivePolicy.copyArtwork(ByteArray(100).inputStream(), output, 99L)
        }
        assertTrue(output.size() <= 99)
        val source = object : InputStream() {
            var left = BackupArchivePolicy.MAX_BUNDLED_IMAGE_BYTES + 1L
            override fun read(): Int = if (left-- > 0) 0 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val size = minOf(left, len.toLong()).toInt()
                left -= size
                return size
            }
        }
        val sink = object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray, off: Int, len: Int) {}
        }
        assertThrows(IOException::class.java) {
            BackupArchivePolicy.copyArtwork(source, sink, BackupArchivePolicy.MAX_TOTAL_IMAGE_BYTES)
        }
    }
}
