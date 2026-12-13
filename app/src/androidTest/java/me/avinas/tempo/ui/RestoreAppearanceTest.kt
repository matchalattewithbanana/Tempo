package me.avinas.tempo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import me.avinas.tempo.ui.appearance.AppearanceAccentSource
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.components.DeepOceanBackground
import me.avinas.tempo.ui.onboarding.restore.ExpandableRestoreCard
import me.avinas.tempo.ui.onboarding.restore.RestoreHeader
import me.avinas.tempo.ui.onboarding.restore.RestoreSectionTitle
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class RestoreAppearanceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun restoreTextRendersInTheActivePalette() {
        val dark = AppearanceSettings(reduceMotion = true)
        val light = dark.copy(tone = AppearanceTone.LIGHT)
        val custom = light.copy(
            accentSource = AppearanceAccentSource.CUSTOM,
            customAccent = "833AB4",
        )
        val settings = mutableStateOf(dark)
        lateinit var foregrounds: Pair<Color, Color>
        compose.setContent {
            TempoTheme(appearance = settings.value, preview = true) {
                val scheme = MaterialTheme.colorScheme
                foregrounds = scheme.onSurface to scheme.onSurfaceVariant
                DeepOceanBackground {
                    Column(Modifier.padding(16.dp)) {
                        RestoreHeader("Restore data", "Bring back your history")
                        RestoreSectionTitle("Backups")
                        ExpandableRestoreCard(
                            title = "Cloud backup",
                            subtitle = "Restore a saved copy",
                            accent = scheme.primary,
                            icon = Icons.Default.CloudDownload,
                            expanded = false,
                            onToggle = {},
                            interactionEnabled = false,
                        ) {}
                    }
                }
            }
        }

        for ((name, appearance) in listOf("dark" to dark, "light" to light, "custom" to custom)) {
            compose.runOnIdle { settings.value = appearance }
            val (onSurface, onSurfaceVariant) = compose.runOnIdle { foregrounds }
            assertRenderedText("Restore data", onSurface, name)
            assertRenderedText("Bring back your history", onSurfaceVariant, name)
            assertRenderedText("Backups", onSurface, name)
            assertRenderedText("Cloud backup", onSurface, name)
            assertRenderedText("Restore a saved copy", onSurfaceVariant, name)
        }
    }

    private fun assertRenderedText(text: String, expected: Color, theme: String) {
        val pixels = compose.onNodeWithText(text, useUnmergedTree = true)
            .captureToImage().toPixelMap()
        var matchingPixels = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val actual = pixels[x, y]
                if (abs(actual.red - expected.red) <= 0.025f &&
                    abs(actual.green - expected.green) <= 0.025f &&
                    abs(actual.blue - expected.blue) <= 0.025f
                ) {
                    matchingPixels++
                }
            }
        }
        assertTrue("$theme: '$text' should render with its active foreground color", matchingPixels >= 8)
    }
}
