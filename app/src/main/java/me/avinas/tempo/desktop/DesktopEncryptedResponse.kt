package me.avinas.tempo.desktop

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Owns the encrypted response wire format, including the actual HTTP body and length. */
internal object DesktopEncryptedResponse {
    fun wrap(response: NanoHTTPD.Response, token: String): NanoHTTPD.Response {
        val plaintext = response.data.use { it.readBytes() }
        // Existing browser and desktop clients expect gzip even for short acknowledgements.
        val compressed = ByteArrayOutputStream().also { output ->
            GZIPOutputStream(output).use { it.write(plaintext) }
        }.toByteArray()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("tempo-body-encrypt-v1".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val key = SecretKeySpec(mac.doFinal(token.toByteArray(Charsets.UTF_8)), "AES")
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encoded = Base64.getUrlEncoder().withoutPadding().encode(
            iv + cipher.doFinal(compressed)
        )
        // A new fixed-length response is essential: changing only the headers or data
        // stream leaves NanoHTTPD's original body length unchanged.
        return NanoHTTPD.newFixedLengthResponse(
            response.status,
            "text/plain; charset=utf-8",
            encoded.inputStream(),
            encoded.size.toLong()
        ).apply {
            addHeader("X-Tempo-Encrypted", "1")
            addHeader("X-Tempo-Compressed", "1")
        }
    }
}
