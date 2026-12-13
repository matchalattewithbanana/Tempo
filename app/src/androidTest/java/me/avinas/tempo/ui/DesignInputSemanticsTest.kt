package me.avinas.tempo.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.designsystem.TempoSearchField
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DesignInputSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun clearingSearchUpdatesQueryWithoutSubmitting() {
        val query = mutableStateOf("Albums")
        var submissions = 0
        compose.setContent {
            TempoSearchField(
                query = query.value,
                onQueryChange = { query.value = it },
                label = "Search",
                clearLabel = "Clear search",
                onSearch = { submissions++ }
            )
        }
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.runOnIdle {
            assertEquals("", query.value)
            assertEquals(0, submissions)
        }
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test
    fun busyConfirmationDisablesBothActions() {
        var confirmed = 0
        var dismissed = 0
        compose.setContent {
            TempoConfirmationDialog(
                title = "Remove",
                message = "Remove the selected item?",
                confirmLabel = "Confirm",
                cancelLabel = "Cancel",
                onConfirm = { confirmed++ },
                onDismiss = { dismissed++ },
                busy = true
            )
        }
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(0, confirmed)
            assertEquals(0, dismissed)
        }
    }
}
