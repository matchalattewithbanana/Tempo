package me.avinas.tempo.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoStatus
import me.avinas.tempo.designsystem.TempoStatusChip
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsRowAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun longTitleAndStatusFitAtDoubleFontScale() {
        val title = "Last player activity with an expanded translation"
        var density = 1f
        compose.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                TempoTheme {
                    TempoSettingsRow(
                        title = title,
                        subtitle = "Waiting for playback",
                        modifier = Modifier.fillMaxWidth().testTag("settings-row"),
                        onClick = {},
                        trailing = { TempoStatusChip(TempoStatus.IDLE, "Waiting for playback") }
                    )
                }
            }
        }
        compose.onNodeWithTag("settings-row").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        val row = compose.onNodeWithTag("settings-row").fetchSemanticsNode().boundsInRoot
        val text = compose.onNodeWithText(title, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Title is too narrow to read", text.width >= 80f * density)
        assertTrue(
            "Title extends outside the row",
            text.left >= row.left && text.right <= row.right
        )
        assertTrue(
            "Title extends outside the row",
            text.top >= row.top && text.bottom <= row.bottom
        )
    }
}
