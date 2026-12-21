package me.avinas.tempo.data.imports

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportByteBudgetTest {
    @Test
    fun exactLimitAllowsEntryEof() {
        BudgetedImportZipStream(archive("first" to "abc", "second" to "de"), 5).use { zip ->
            assertEquals("first", zip.nextEntry.name)
            assertEquals("abc", zip.readBytes().decodeToString())
            assertEquals("second", zip.nextEntry.name)
            assertEquals("de", zip.readBytes().decodeToString())
            assertNull(zip.nextEntry)
        }
    }

    @Test
    fun skippedMemberBytesStillConsumeTheArchiveBudget() {
        BudgetedImportZipStream(archive("ignored" to "four", "history" to "abc"), 5).use { zip ->
            assertEquals("ignored", zip.nextEntry.name)
            assertEquals("history", zip.nextEntry.name)
            assertEquals('a'.code, zip.read())
            assertThrows(ImportByteLimitExceeded::class.java) { zip.read() }
            assertThrows(ImportByteLimitExceeded::class.java) { zip.closeEntry() }
        }
    }

    @Test
    fun cancellingDuringMemberDrainStopsFurtherReads() {
        var cancelled = false
        BudgetedImportZipStream(archive("ignored" to "four", "history" to "abc"), 10) {
            if (cancelled) throw CancellationException()
        }.use { zip ->
            assertEquals("ignored", zip.nextEntry.name)
            cancelled = true
            assertThrows(CancellationException::class.java) { zip.nextEntry }
        }
    }

    @Test
    fun plainInputStopsAtTheBudgetEvenForSingleByteReads() {
        BudgetedImportStream("abc".byteInputStream(), 2L).use { stream ->
            assertEquals('a'.code, stream.read())
            assertEquals('b'.code, stream.read())
            assertThrows(ImportByteLimitExceeded::class.java) { stream.read() }
        }
        BudgetedImportStream("ab".byteInputStream(), 2L).use { stream ->
            assertEquals("ab", stream.readBytes().decodeToString())
        }
    }

    @Test
    fun lengthProbeCannotOverflowTheBudget() {
        val budget = ImportByteBudget(Long.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, budget.readLength(Int.MAX_VALUE))
        budget.consume(Int.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, budget.readLength(Int.MAX_VALUE))
    }

    private fun archive(vararg members: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, content) in members) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.encodeToByteArray())
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
