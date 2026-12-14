package me.avinas.tempo.ui

import android.util.Log
import android.view.View
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ComposeTimeoutException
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
    fun modalOpensAndClosesWithContentAction() {
        val open = mutableStateOf(false)
        compose.setContent {
            Button(onClick = { open.value = true }) {
                Text("Open details")
            }
            if (open.value) {
                ProfileModal("Badge details", onDismiss = { open.value = false }) {
                    Button(onClick = { open.value = false }) {
                        Text("Close details")
                    }
                }
            }
        }

        compose.onNodeWithText("Open details").performClick()
        compose.onNodeWithText("Close details").assertExists().performClick()
        compose.onNodeWithText("Close details").assertDoesNotExist()
        compose.onNodeWithText("Open details").assertExists()
    }

    // CI issue #159: this real window-focus regression runs as nonblocking evidence.
    @Test
    fun backDismissesOnlyTheTopModal() {
        val detailOpen = mutableStateOf(false)
        val shareOpen = mutableStateOf(false)
        val profileView = AtomicReference<View>()
        val detailView = AtomicReference<View>()
        val shareView = AtomicReference<View>()
        compose.setContent {
            val view = LocalView.current
            SideEffect { profileView.set(view) }
            Button(onClick = { detailOpen.value = true }) {
                Text("Profile content")
            }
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

        // Establish the activity window before opening any dialog, matching
        // the real flow instead of racing the activity's first window layout.
        compose.onNodeWithText("Profile content").assertExists()
        awaitFocusedWindow("Profile", profileView)
        compose.onNodeWithText("Profile content").performClick()
        compose.onNodeWithText("Details content").assertExists()
        awaitFocusedWindow("Details", detailView)
        compose.onNodeWithText("Details content").performClick()
        compose.onNodeWithText("Share content").assertExists()
        // Send Back through the system input path, not an Espresso root or a
        // retained LocalView that can become stale when a dialog window changes.
        awaitFocusedWindow("Share", shareView)
        pressSystemBack()
        awaitDismissed("Share content")
        compose.onNodeWithText("Details content").assertExists()

        awaitFocusedWindow("Details", detailView)
        pressSystemBack()
        awaitDismissed("Details content")
        compose.onNodeWithText("Profile content").assertExists()
    }

    private fun awaitFocusedWindow(label: String, view: AtomicReference<View>) {
        // Compose semantics can appear before the platform transfers input focus.
        try {
            compose.waitUntil(timeoutMillis = 10_000L) {
                compose.runOnIdle { view.get()?.hasWindowFocus() == true }
            }
        } catch (failure: ComposeTimeoutException) {
            val state = compose.runOnIdle {
                val current = view.get()
                "attached=${current?.isAttachedToWindow}, " +
                    "shown=${current?.isShown}, focused=${current?.hasWindowFocus()}"
            }
            Log.e("ProfileModalTest", "$label window did not gain focus: $state")
            throw failure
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
