package me.avinas.tempo.desktop

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Authenticates LAN discovery without disclosing the QR secret to untrusted mDNS responders. */
internal object DesktopDiscoveryProof {
    fun validNonce(nonce: String): Boolean =
        nonce.length == 32 && nonce.all { it in '0'..'9' || it in 'a'..'f' }

    private fun proof(token: String, direction: String, nonce: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(token.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal("tempo-discovery-$direction-v1\n$nonce".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
    fun matches(token: String, nonce: String, supplied: String): Boolean =
        validNonce(nonce) && MessageDigest.isEqual(
            proof(token, "request", nonce).toByteArray(Charsets.US_ASCII),
            supplied.toByteArray(Charsets.US_ASCII)
        )
    fun response(token: String, nonce: String): String = proof(token, "response", nonce)
}
