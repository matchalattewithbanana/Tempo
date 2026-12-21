package me.avinas.tempo.gallery

import android.app.Application
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureScreenRoboImage
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceTone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h800dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GalleryModalTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun captureOpenWindows() {
        val preset = AppearancePreset.valueOf(System.getProperty("tempo.gallery"))
        val tone = AppearanceTone.valueOf(System.getProperty("tempo.galleryTone"))
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        val directory = "$root/$preset/$tone"
        val sample = mutableStateOf<Pair<GalleryOverlay, Int>?>(null)
        compose.setContent {
            sample.value?.let { (overlay, percent) ->
                key(overlay, percent) {
                    DesignSystemGallery(GalleryPage.FEEDBACK, preset, tone, percent / 100f, overlay)
                }
            }
        }
        for (overlay in GalleryOverlay.entries) {
            for (percent in listOf(100, 130, 200)) {
                compose.runOnIdle { sample.value = overlay to percent }
                compose.onNodeWithTag(overlay.name, useUnmergedTree = true)
                    .assertIsDisplayed()
                captureScreenRoboImage(filePath = "$directory/${overlay}_$percent.png")
                compose.runOnIdle { sample.value = null }
            }
        }
    }
}
