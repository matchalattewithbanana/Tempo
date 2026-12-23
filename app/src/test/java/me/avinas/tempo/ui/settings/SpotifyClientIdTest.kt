package me.avinas.tempo.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyClientIdTest {
    @Test
    fun onlyAValidBuiltInIdCanReplaceAnEmptyOverride() {
        val id = "0123456789abcdef0123456789ABCDEF"
        assertTrue(validSpotifyClientId(id, ""))
        assertTrue(validSpotifyClientId("", id))
        assertFalse(validSpotifyClientId("", ""))
        assertFalse(validSpotifyClientId(id.drop(1), id))
        assertFalse(validSpotifyClientId(id + "0", ""))
        assertFalse(validSpotifyClientId("g".repeat(32), id))
    }
}
