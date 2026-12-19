package me.avinas.tempo.service

import com.squareup.moshi.JsonDataException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OfflinePayloadDecodeTest {
    @Test
    fun malformedPayloadIsDistinguishedFromValidData() {
        assertEquals("event", decodePayload { "event" })
        assertNull(decodePayload<String> { throw JsonDataException("invalid field") })
        assertNull(decodePayload<String> { throw IOException("malformed JSON") })
    }

    @Test
    fun unexpectedDecoderFailureIsNotQuarantinedAsCorruption() {
        val failure = IllegalStateException("decoder unavailable")
        assertSame(
            failure,
            runCatching {
                decodePayload<String> { throw failure }
            }.exceptionOrNull()
        )
        val fatal = AssertionError("unexpected fatal error")
        assertSame(fatal, runCatching { decodePayload<String> { throw fatal } }.exceptionOrNull())
    }
}
