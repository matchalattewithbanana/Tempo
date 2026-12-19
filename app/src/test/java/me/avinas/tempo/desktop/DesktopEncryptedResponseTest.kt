package me.avinas.tempo.desktop

import fi.iki.elonen.NanoHTTPD
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DesktopEncryptedResponseTest {
    @Test fun shortAcknowledgementIsActuallyEncryptedAndCompressed() {
        val token = "a".repeat(64)
        val body = """{"ok":true,"accepted":1,"duplicates":0}"""
        val response = DesktopEncryptedResponse.wrap(
            NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "application/json",
                body
            ),
            token
        )
        assertEquals("1", response.getHeader("X-Tempo-Encrypted"))
        assertEquals("1", response.getHeader("X-Tempo-Compressed"))
        assertEquals(NanoHTTPD.Response.Status.OK, response.status)
        val encoded = response.data.use { it.readBytes() }
        assertFalse(encoded.contentEquals(body.toByteArray()))
        val raw = Base64.getUrlDecoder().decode(encoded)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("tempo-body-encrypt-v1".toByteArray(), "HmacSHA256"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(mac.doFinal(token.toByteArray()), "AES"),
            GCMParameterSpec(128, raw.copyOfRange(0, 12))
        )
        val decrypted = cipher.doFinal(raw.copyOfRange(12, raw.size))
        assertEquals(
            body,
            GZIPInputStream(decrypted.inputStream()).bufferedReader().use {
                it.readText()
            }
        )
    }
}
