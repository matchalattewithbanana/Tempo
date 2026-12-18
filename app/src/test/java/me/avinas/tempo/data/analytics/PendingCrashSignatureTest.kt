package me.avinas.tempo.data.analytics

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PendingCrashSignatureTest {
    private fun decode(text: String): Crash? =
        readPendingCrash(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)), "fixture")

    @Test
    fun validLegacySignatureRemainsReadable() {
        assertEquals(
            Crash("a.b.C", "d(SourceFile:42)", "fixture"),
            decode("a.b.C\nd(SourceFile:42)\n")
        )
        assertEquals(
            Crash("a.b.C", "d(SourceFile:42)", "fixture"),
            decode("a.b.C\r\nd(SourceFile:42)\r\n")
        )
    }

    @Test
    fun emptyTruncatedAndMalformedSignaturesAreRejected() {
        assertNull(decode(""))
        assertNull(decode("a.b.C\n"))
        assertNull(decode("a.b.C\nnot a frame\n"))
        assertNull(decode("a.b.C\nd(SourceFile:42)\nextra line"))
        assertNull(decode("invalid class\nd(SourceFile:42)\n"))
    }

    @Test
    fun maximumReadIsIndependentOfFileSize() {
        val input = ByteArrayInputStream(ByteArray(100_000) { 'x'.code.toByte() })
        assertNull(readPendingCrash(input, "fixture"))
        assertEquals(100_000 - 257, input.available())
    }

    @Test
    fun transientReadFailureIsNotTreatedAsCorruption() {
        val failure = IOException("temporary read failure")
        val input = object : InputStream() {
            override fun read(): Int = throw failure
        }
        assertSame(failure, runCatching { readPendingCrash(input, "fixture") }.exceptionOrNull())
    }
}
