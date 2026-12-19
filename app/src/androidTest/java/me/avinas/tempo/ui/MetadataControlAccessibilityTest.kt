package me.avinas.tempo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import me.avinas.tempo.R
import me.avinas.tempo.ui.components.SettingsOption
import me.avinas.tempo.ui.components.SettingsSwitch
import me.avinas.tempo.ui.home.components.EngagementVisualizer
import org.junit.Rule
import org.junit.Test

class MetadataControlAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun settingsRowsExposeButtonAndSingleToggle() {
        val checked = mutableStateOf(false)
        compose.setContent {
            Column {
                SettingsOption("Open settings", onClick = {})
                SettingsSwitch("Tracking", checked = checked.value, onCheckedChange = {
                    checked.value =
                        it
                })
            }
        }
        compose.onNodeWithText(
            "Open settings"
        ).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithText("Tracking").assertIsOff().performClick().assertIsOn()
    }

    @Test fun engagementGaugesExposeMeaningAndValue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            Column {
                EngagementVisualizer(0.75f, Color.Blue)
                EngagementVisualizer(-0.25f, Color.Red)
            }
        }
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_completion_rate_value, 75)
        ).assertExists()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_skip_rate_value, 25)
        ).assertExists()
    }
}
