package me.avinas.tempo.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import me.avinas.tempo.ui.appearance.AppearancePaletteResolver
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoExpressiveTilesTest {
    private fun contrast(a: Color, b: Color): Float {
        val max = maxOf(a.luminance(), b.luminance())
        val min = minOf(a.luminance(), b.luminance())
        return (max + 0.05f) / (min + 0.05f)
    }

    @Test fun `keep semantic text when both tonal surfaces are readable`() {
        val foreground = Color(0xFFF7F7F7)
        assertEquals(
            foreground,
            tileForegroundFor(
                Color(0xFF181E27),
                Color(0xFF273543),
                foreground
            )
        )
    }

    @Test fun `recover readable text across bright and dark custom tiles`() {
        val cases = listOf(
            Triple(Color(0xFFF9F3D8), Color(0xFFEACF99), Color(0xFFEFEFEF)),
            Triple(Color(0xFF121F24), Color(0xFF274047), Color(0xFF222222)),
            Triple(Color(0xFFE0F2FA), Color(0xFFB3DCEC), Color(0xFFEFEFEF))
        )
        cases.forEach { (surface, icon, preferred) ->
            val chosen = tileForegroundFor(surface, icon, preferred)
            assertTrue(contrast(chosen, surface) >= 4.5f)
            assertTrue(contrast(chosen, icon) >= 4.5f)
        }
    }

    @Test
    fun distinctReadableSettingsTones() {
        for (preset in AppearancePreset.entries) {
            for (tone in AppearanceTone.entries) {
                val palette = AppearancePaletteResolver.resolve(AppearanceSettings(preset, tone))
                val distinct = mutableListOf<Color>()
                for (tile in TempoTileTone.entries) {
                    val swatch = settingsTileSwatch(
                        tile,
                        palette.surface,
                        palette.onSurface,
                        palette.isDark,
                        RectangleShape
                    )
                    val label = "$preset $tone $tile"
                    val base = swatch.container
                    assertTrue(label, contrast(swatch.foreground, base) >= 4.5f)
                    assertTrue(label, contrast(swatch.foreground, swatch.iconContainer) >= 4.5f)
                    // Ignore differences smaller than six sRGB steps on every channel.
                    if (distinct.none { closeColors(it, base) }) distinct.add(base)
                }
                assertTrue("$preset $tone", distinct.size >= 4)
            }
        }
    }

    private fun closeColors(a: Color, b: Color): Boolean = maxOf(
        kotlin.math.abs(a.red - b.red),
        kotlin.math.abs(a.green - b.green),
        kotlin.math.abs(a.blue - b.blue)
    ) < 6f / 255f
}
