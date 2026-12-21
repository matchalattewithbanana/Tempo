package me.avinas.tempo.gallery

import android.app.Application
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceTone
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h1400dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignSystemGalleryTest {
    @Test
    fun capturePages() {
        val preset = AppearancePreset.valueOf(System.getProperty("tempo.gallery"))
        val tone = AppearanceTone.valueOf(System.getProperty("tempo.galleryTone"))
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        val directory = "$root/$preset/$tone"
        for (page in GalleryPage.entries) {
            for (percent in listOf(100, 130, 200)) {
                captureRoboImage(filePath = "$directory/${page}_$percent.png") {
                    DesignSystemGallery(page, preset, tone, percent / 100f)
                }
            }
        }
    }
}
