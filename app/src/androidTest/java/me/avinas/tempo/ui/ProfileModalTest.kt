package me.avinas.tempo.ui

import android.view.View
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicReference
import me.avinas.tempo.ui.profile.ProfileModal
import org.junit.Rule
import org.junit.Test

class ProfileModalTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun backDismissesOnlyTheTopModal() {
        val detailOpen = mutableStateOf(true)
        val shareOpen = mutableStateOf(false)
        val detailView = AtomicReference<View>()
        val shareView = AtomicReference<View>()
        compose.setContent {
            Text("Profile content")
            if (detailOpen.value) {
                ProfileModal("Badge details", onDismiss = { detailOpen.value = false }) {
                    val view = LocalView.current
                    SideEffect { detailView.set(view) }
                    Button(onClick = { shareOpen.value = true }) {
                        Text("Details content")
                    }
                }
            }
            if (shareOpen.value) {
                ProfileModal("Share preview", onDismiss = { shareOpen.value = false }) {
                    val view = LocalView.current
                    SideEffect { shareView.set(view) }
                    Text("Share content")
                }
            }
        }

        // Match the real profile flow: establish the detail window before
        // opening a second dialog from an interaction inside it.
        compose.onNodeWithText("Details content").assertExists()
        awaitFocusedWindow(detailView)
        compose.onNodeWithText("Details content").performClick()
        compose.onNodeWithText("Share content").assertExists()
        // Send Back through the system input path, not an Espresso root or a
        // retained LocalView that can become stale when a dialog window changes.
        awaitFocusedWindow(shareView)
        pressSystemBack()
        awaitDismissed("Share content")
        compose.onNodeWithText("Details content").assertExists()

        awaitFocusedWindow(detailView)
        pressSystemBack()
        awaitDismissed("Details content")
        compose.onNodeWithText("Profile content").assertExists()
    }

    private fun awaitFocusedWindow(view: AtomicReference<View>) {
        // Compose semantics can appear before the platform transfers input focus.
        // Wait for the window which must actually receive the next Back event.
        compose.waitUntil(timeoutMillis = 10_000L) {
            compose.runOnIdle { view.get()?.hasWindowFocus() == true }
        }
    }

    private fun pressSystemBack() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        compose.waitForIdle()
        val output = instrumentation.uiAutomation.executeShellCommand(
            "input keyevent KEYCODE_BACK"
        )
        android.os.ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
        compose.waitForIdle()
    }

    private fun awaitDismissed(text: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(text).assertDoesNotExist()
    }
}
