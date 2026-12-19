package me.avinas.tempo.desktop

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopDiscoveryProofTest {
    @Test fun requestAndResponseUseDifferentDomains() {
        val token = "ab".repeat(32)
        val nonce = "12".repeat(16)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(token.toByteArray(), "HmacSHA256"))
        val request = mac.doFinal("tempo-discovery-request-v1\n$nonce".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        assertTrue(DesktopDiscoveryProof.matches(token, nonce, request))
        assertFalse(DesktopDiscoveryProof.matches("wrong", nonce, request))
        assertFalse(DesktopDiscoveryProof.matches(token, "34".repeat(16), request))
        assertFalse(
            DesktopDiscoveryProof.matches(
                token,
                nonce,
                DesktopDiscoveryProof.response(token, nonce)
            )
        )
        assertFalse(DesktopDiscoveryProof.validNonce("bad"))
    }
}
