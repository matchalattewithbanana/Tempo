package me.avinas.tempo.ui.components

import android.app.Application
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.designsystem.TempoDialogAlternative
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TempoConfirmationDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun busyDraftBlocksEveryExitAndBackNeverDiscards() {
        val busy = mutableStateOf(false)
        val events = mutableListOf<String>()
        compose.setContent {
            TempoConfirmationDialog(
                title = "Save changes?",
                message = "Draft",
                confirmLabel = "Save",
                cancelLabel = "Keep editing",
                onConfirm = {
                    events.add("save")
                    busy.value = true
                },
                onDismiss = { events.add("keep") },
                busy = busy.value,
                alternative = TempoDialogAlternative("Discard") { events.add("discard") }
            )
        }
        compose.onNodeWithText("Save").performClick()
        for (label in listOf("Save", "Keep editing", "Discard")) {
            compose.onNodeWithText(label).assertIsNotEnabled()
        }
        pressBack()
        compose.runOnIdle {
            assertEquals(listOf("save"), events)
            busy.value = false
        }
        compose.waitForIdle()
        pressBack()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle { assertEquals(listOf("save", "keep", "keep", "discard"), events) }
    }

    private fun pressBack() {
        compose.runOnIdle {
            val dialog = checkNotNull(ShadowDialog.getLatestDialog())
            (dialog as OnBackPressedDispatcherOwner).onBackPressedDispatcher.onBackPressed()
        }
    }
}
