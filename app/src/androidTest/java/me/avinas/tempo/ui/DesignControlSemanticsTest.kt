package me.avinas.tempo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoFilterChip
import me.avinas.tempo.designsystem.TempoIconAction
import me.avinas.tempo.designsystem.TempoSwitchRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DesignControlSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun busyActionIsDisabledAndIconActionHasLabel() {
        var clicks = 0
        compose.setContent {
            Column {
                TempoActionButton("Saving", { clicks++ }, busy = true)
                TempoIconAction(Icons.Filled.Check, "Confirm", { clicks++ })
            }
        }
        compose.onNodeWithText("Saving").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Confirm").performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun filterPublishesSelectionAndToggles() {
        val selected = mutableStateOf(false)
        compose.setContent {
            TempoFilterChip("Albums", selected.value, { selected.value = it })
        }
        compose.onNodeWithText("Albums").assertIsNotSelected().performClick().assertIsSelected()
    }

    @Test
    fun switchOwnsExactlyOneAction() {
        val checked = mutableStateOf(false)
        compose.setContent {
            TempoSwitchRow("Track plays", checked.value, { checked.value = it })
        }
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Track plays").assertIsOff().performClick().assertIsOn()
    }

    @Test
    fun primaryControlsReserveMinimumLayoutDimensions() {
        compose.setContent {
            Column {
                TempoActionButton("Save", {})
                TempoIconAction(Icons.Filled.Check, "Confirm", {})
                TempoSwitchRow("Track plays", false, {})
            }
        }
        compose.onNodeWithText("Save")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Confirm")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Track plays")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun disabledIconActionRetainsItsAccessibleLabel() {
        compose.setContent {
            TempoIconAction(Icons.Filled.Check, "Confirm", {}, enabled = false)
        }
        compose.onNodeWithContentDescription("Confirm")
            .assertIsNotEnabled()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }
}
