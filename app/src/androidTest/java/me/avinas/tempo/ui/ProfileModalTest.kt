package me.avinas.tempo.ui

import android.view.KeyEvent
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
import me.avinas.tempo.ui.profile.ProfileModal
import org.junit.Rule
import org.junit.Test

class ProfileModalTest {
    @get:Rule val compose = createComposeRule()

    @Test fun backDismissesOnlyTheTopModal() {
        val detailOpen = mutableStateOf(true)
        val shareOpen = mutableStateOf(false)
        var detailView: View? = null
        var shareView: View? = null
        compose.setContent {
            Text("Profile content")
            if (detailOpen.value) {
                ProfileModal("Badge details", onDismiss = { detailOpen.value = false }) {
                    val view = LocalView.current
                    SideEffect { detailView = view }
                    Button(onClick = { shareOpen.value = true }) {
                        Text("Details content")
                    }
                }
            }
            if (shareOpen.value) {
                ProfileModal("Share preview", onDismiss = { shareOpen.value = false }) {
                    val view = LocalView.current
                    SideEffect { shareView = view }
                    Text("Share content")
                }
            }
        }

        // Match the real profile flow: establish the detail window before
        // opening a second dialog from an interaction inside it.
        compose.onNodeWithText("Details content").assertExists()
        awaitWindowFocus { detailView }
        compose.onNodeWithText("Details content").performClick()
        compose.onNodeWithText("Share content").assertExists()
        // Espresso's default root matcher can select the underlying Activity
        // instead of either dialog. Wait for actual dialog focus and inject a
        // real system Back key, keeping the production dismissal path intact.
        pressBackWhenFocused { shareView }
        awaitDismissed("Share content")
        compose.onNodeWithText("Details content").assertExists()

        pressBackWhenFocused { detailView }
        awaitDismissed("Details content")
        compose.onNodeWithText("Profile content").assertExists()
    }

    private fun awaitWindowFocus(view: () -> View?) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        compose.waitUntil(timeoutMillis = 15_000L) {
            var focused = false
            instrumentation.runOnMainSync {
                focused = view()?.let { it.isAttachedToWindow && it.hasWindowFocus() } == true
            }
            focused
        }
    }

    private fun pressBackWhenFocused(view: () -> View?) {
        awaitWindowFocus(view)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }

    private fun awaitDismissed(text: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(text).assertDoesNotExist()
    }
}
