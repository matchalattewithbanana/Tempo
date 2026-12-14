package me.avinas.tempo.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import me.avinas.tempo.designsystem.TempoIconAction
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Rule
import org.junit.Test

class TempoActionTouchTargetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun everyActionPriorityAndIconRetainMinimumSize() {
        compose.setContent {
            TempoTheme(appearance = AppearanceSettings()) {
                Column {
                    TempoActionPriority.entries.forEach { priority ->
                        TempoActionButton(
                            label = priority.name,
                            onClick = {},
                            priority = priority,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    TempoIconAction(
                        icon = Icons.Filled.Close,
                        label = "Close fixture",
                        onClick = {},
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        TempoActionPriority.entries.forEach { priority ->
            compose.onNodeWithText(priority.name)
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithContentDescription("Close fixture")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }
}
