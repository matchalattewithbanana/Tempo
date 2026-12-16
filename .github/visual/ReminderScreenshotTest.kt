package me.avinas.tempo.ui.components

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.io.File
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceShape
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h800dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun spotlightReminderLightSoft() =
        capture(AppearanceTone.LIGHT, AppearanceShape.SOFT, "light-soft")

    @Test
    fun spotlightReminderDarkSharp() =
        capture(AppearanceTone.DARK, AppearanceShape.SHARP, "dark-sharp")

    private fun capture(tone: AppearanceTone, shape: AppearanceShape, label: String) {
        val settings = AppearanceSettings(tone = tone, shape = shape, reduceMotion = true)
        val policy = AppearanceRuntimePolicy.resolve(
            settings = settings,
            systemAnimationsEnabled = false,
            powerSave = false,
            lowRam = false,
            thermalLimited = false,
            foreground = true
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppearanceRuntimePolicyOverride provides policy) {
                TempoTheme(appearance = settings, preview = true) {
                    SpotlightReminderPopup(
                        type = SpotlightReminderType.WEEKLY,
                        // Keep the period label independent of the CI runner's date.
                        timeRange = TimeRange.ALL_TIME,
                        onDismiss = {},
                        onViewStory = {}
                    )
                }
            }
        }

        // The dialog window exists before LaunchedEffect reveals its content.
        compose.waitForIdle()
        compose.onNodeWithText("WEEKLY STORY").assertIsDisplayed()
        val image = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File("src/test/screenshots/components/spotlight-reminder-$label.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
