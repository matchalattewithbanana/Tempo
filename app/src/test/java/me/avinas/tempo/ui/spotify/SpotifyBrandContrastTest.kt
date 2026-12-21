package me.avinas.tempo.ui.spotify

import androidx.compose.ui.graphics.luminance
import me.avinas.tempo.designsystem.BrandColors
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyBrandContrastTest {
    @Test
    fun brandForegroundRemainsReadableOnGreenControls() {
        val background = BrandColors.SpotifyGreen.luminance()
        val foreground = BrandColors.SpotifyBlack.luminance()
        val ratio = (background + 0.05f) / (foreground + 0.05f)
        assertTrue("Spotify control contrast was $ratio", ratio >= 4.5f)
    }
}
