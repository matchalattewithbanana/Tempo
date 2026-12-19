package me.avinas.tempo.ui.desktop
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopManualPairingTest {
    @Test fun directPairingRequiresNoCallbackAndAValidToken() {
        assertTrue(validManualPairing("", "", "a".repeat(32)))
        assertFalse(validManualPairing("", "", "short"))
        assertFalse(validManualPairing("", "8766", "a".repeat(32)))
    }

    @Test fun callbackPairingValidatesBothEndpointFields() {
        val token = "a".repeat(32)
        assertTrue(validManualPairing("192.168.0.131", "8766", token))
        assertFalse(validManualPairing("192.168.0.131", "65536", token))
        assertFalse(validManualPairing("192.168.0.999", "8766", token))
        assertFalse(validManualPairing("192.168.0.131", "", token))
    }
}
