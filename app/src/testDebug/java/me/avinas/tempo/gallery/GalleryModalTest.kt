package me.avinas.tempo.gallery

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureScreenRoboImage
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceTone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    qualifiers = "en-rUS-w360dp-h800dp-mdpi",
    application = GalleryTestApplication::class
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GalleryModalTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun captureAtStandardScale() = captureWindows(100)

    @Test
    fun captureAtMediumScale() = captureWindows(130)

    @Test
    fun captureAtLargeScale() = captureWindows(200)

    private fun captureWindows(percent: Int) {
        val preset = AppearancePreset.valueOf(System.getProperty("tempo.gallery"))
        val tone = AppearanceTone.valueOf(System.getProperty("tempo.galleryTone"))
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        val directory = "$root/$preset/$tone"
        val sample = mutableStateOf<GalleryOverlay?>(null)
        val initialScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(percent / 100f)
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val overlay = sample.value
                        if (overlay != null) {
                            key(overlay) {
                                DesignSystemGallery(
                                    GalleryPage.FEEDBACK,
                                    preset,
                                    tone,
                                    overlay = overlay
                                )
                            }
                        }
                    }
                }
                for (overlay in GalleryOverlay.entries) {
                    compose.runOnIdle { sample.value = overlay }
                    compose.onNodeWithTag(overlay.name, useUnmergedTree = true).assertIsDisplayed()
                    captureScreenRoboImage(filePath = "$directory/${overlay}_$percent.png")
                    compose.runOnIdle { sample.value = null }
                }
            }
        } finally {
            RuntimeEnvironment.setFontScale(initialScale)
        }
    }
}
