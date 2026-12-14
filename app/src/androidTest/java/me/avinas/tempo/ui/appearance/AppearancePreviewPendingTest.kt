package me.avinas.tempo.ui.appearance

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import me.avinas.tempo.R
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Rule
import org.junit.Test

class AppearancePreviewPendingTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun pendingCaptionTracksUnsavedChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val caption = context.getString(R.string.appearance_preview_pending)
        val pending = mutableStateOf(false)
        val settings = AppearanceSettings()

        compose.setContent {
            TempoTheme(appearance = settings) {
                AppearancePreviewPanel(settings, hasUnappliedChanges = pending.value)
            }
        }

        compose.onNodeWithText(caption).assertDoesNotExist()
        compose.runOnIdle { pending.value = true }
        compose.onNodeWithText(caption).assertExists()
        compose.runOnIdle { pending.value = false }
        compose.onNodeWithText(caption).assertDoesNotExist()
    }
}
