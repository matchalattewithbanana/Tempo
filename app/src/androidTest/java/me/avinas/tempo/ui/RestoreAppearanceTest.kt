package me.avinas.tempo.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.DriveBackupInfo
import me.avinas.tempo.ui.appearance.AppearanceAccentSource
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.components.DeepOceanBackground
import me.avinas.tempo.ui.components.ImportConflictDialog
import me.avinas.tempo.ui.onboarding.restore.DriveRestoreConfirmationDialog
import me.avinas.tempo.ui.onboarding.restore.ExpandableRestoreCard
import me.avinas.tempo.ui.onboarding.restore.RestoreHeader
import me.avinas.tempo.ui.onboarding.restore.RestoreProgressDialog
import me.avinas.tempo.ui.onboarding.restore.RestoreSectionTitle
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RestoreAppearanceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun restoreTextRendersInTheActivePalette() {
        val dark = AppearanceSettings(reduceMotion = true)
        val light = dark.copy(tone = AppearanceTone.LIGHT)
        val oled = dark.copy(tone = AppearanceTone.OLED)
        val custom = light.copy(
            accentSource = AppearanceAccentSource.CUSTOM,
            customAccent = "833AB4"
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
                            interactionEnabled = false
                        ) {}
                    }
                }
            }
        }

        for ((name, appearance) in listOf(
            "dark" to dark,
            "light" to light,
            "OLED" to oled,
            "custom" to custom
        )) {
            compose.runOnIdle { settings.value = appearance }
            val (onSurface, onSurfaceVariant) = compose.runOnIdle { foregrounds }
            assertRenderedText("Restore data", onSurface, name)
            assertRenderedText("Bring back your history", onSurfaceVariant, name)
            assertRenderedText("Backups", onSurface, name)
            assertRenderedText("Cloud backup", onSurface, name)
            assertRenderedText("Restore a saved copy", onSurfaceVariant, name)
        }
    }

    @Test fun restoreConflictActionsRenderAndStayReachableAtDoubleFontScale() {
        val selected = mutableListOf<String>()
        var titleColor = Color.Unspecified
        compose.setContent {
            OledLargeText {
                titleColor = AlertDialogDefaults.titleContentColor
                ImportConflictDialog(
                    title = stringResource(R.string.restore_options),
                    onCancel = { selected += "cancel" },
                    onSkip = { selected += "skip" },
                    onReplace = { selected += "replace" }
                )
            }
        }

        compose.onNodeWithText("Restore Options").assertIsDisplayed()
        // Compose can capture dialog windows starting at API 28.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertRenderedText(
                "Restore Options",
                compose.runOnIdle {
                    titleColor
                },
                "OLED, font scale 2"
            )
        }
        compose.onNodeWithText(
            "Skip Duplicates"
        ).assertIsDisplayed().performClick()
        compose.onNodeWithText(
            "Replace Existing"
        ).assertIsDisplayed().performClick()
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("skip", "replace", "cancel"), selected) }
    }

    @Test fun cloudConfirmationActionsStayReachableAtDoubleFontScale() {
        val selected = mutableListOf<String>()
        compose.setContent {
            OledLargeText {
                DriveRestoreConfirmationDialog(
                    backup = DriveBackupInfo("backup", "export.tempo", 0L, 1024L, null, null),
                    onCancel = { selected += "cancel" },
                    onRestore = { selected += "restore" }
                )
            }
        }

        compose.onNodeWithText("Restore this backup?").assertIsDisplayed()
        compose.onNodeWithText("Restore").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("restore", "cancel"), selected) }
    }

    @Test fun restoreProgressExposesDeterminateAndIndeterminateStatesInOledMode() {
        val progress = mutableStateOf<Float?>(0.4f)
        compose.setContent {
            OledLargeText {
                RestoreProgressDialog(
                    title = "Restoring from Cloud…",
                    status = "Reading listening history",
                    progress = progress.value
                )
            }
        }

        compose.onNodeWithText("Reading listening history").assertIsDisplayed()
        assertProgress(ProgressBarRangeInfo(0.4f, 0f..1f))
        compose.runOnIdle { progress.value = null }
        assertProgress(ProgressBarRangeInfo.Indeterminate)
    }

    private fun assertProgress(expected: ProgressBarRangeInfo) {
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, expected)
        )
            .assertIsDisplayed()
    }

    @Composable
    private fun OledLargeText(content: @Composable () -> Unit) {
        val density = Density(LocalDensity.current.density, fontScale = 2f)
        CompositionLocalProvider(LocalDensity provides density) {
            TempoTheme(
                appearance = AppearanceSettings(tone = AppearanceTone.OLED, reduceMotion = true),
                preview = true,
                content = content
            )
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
        assertTrue(
            "$theme: '$text' should render with its active foreground color",
            matchingPixels >= 8
        )
    }
}
