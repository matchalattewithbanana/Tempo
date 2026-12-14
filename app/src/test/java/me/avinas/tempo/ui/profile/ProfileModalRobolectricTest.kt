package me.avinas.tempo.ui.profile

import android.app.Application
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h400dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileModalRobolectricTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun backCallbacksDismissOnlyTheTopDialog() {
        val detailOpen = mutableStateOf(false)
        val shareOpen = mutableStateOf(false)
        compose.setContent {
            Button(onClick = { detailOpen.value = true }) {
                Text("Profile content")
            }
            if (detailOpen.value) {
                ProfileModal("Badge details", onDismiss = { detailOpen.value = false }) {
                    Button(onClick = { shareOpen.value = true }) {
                        Text("Details content")
                    }
                }
            }
            if (shareOpen.value) {
                ProfileModal("Share preview", onDismiss = { shareOpen.value = false }) {
                    Text("Share content")
                }
            }
        }

        compose.onNodeWithText("Profile content").performClick()
        compose.onNodeWithText("Details content").assertExists()
        val detail = compose.runOnIdle { checkNotNull(ShadowDialog.getLatestDialog()) }
        compose.onNodeWithText("Details content").performClick()
        compose.onNodeWithText("Share content").assertExists()
        val share = compose.runOnIdle { checkNotNull(ShadowDialog.getLatestDialog()) }

        // Exercise each actual dialog callback without relying on emulator window focus.
        compose.runOnIdle {
            assertNotSame(detail, share)
            assertTrue(detail.isShowing)
            assertTrue(share.isShowing)
            (share as OnBackPressedDispatcherOwner).onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("Share content").assertDoesNotExist()
        compose.onNodeWithText("Details content").assertExists()
        compose.runOnIdle {
            assertFalse(shareOpen.value)
            assertTrue(detailOpen.value)
            (detail as OnBackPressedDispatcherOwner).onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("Details content").assertDoesNotExist()
        compose.onNodeWithText("Profile content").assertExists()
        compose.runOnIdle { assertFalse(detailOpen.value) }
    }
}
