package me.avinas.tempo.ui.settings

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.data.local.entities.ManualContentMark
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h400dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContentOverrideScreenshotTest {
    @Test
    fun dark() = capture(AppearanceTone.DARK, "dark")

    @Test
    fun light() = capture(AppearanceTone.LIGHT, "light")

    private fun capture(tone: AppearanceTone, label: String) {
        captureRoboImage(filePath = "src/test/screenshots/content-override-$label.png") {
            val settings = AppearanceSettings(tone = tone, reduceMotion = true)
            val policy = AppearanceRuntimePolicy.resolve(
                settings = settings,
                systemAnimationsEnabled = false,
                powerSave = false,
                lowRam = false,
                thermalLimited = false,
                foreground = true
            )
            CompositionLocalProvider(LocalAppearanceRuntimePolicyOverride provides policy) {
                TempoTheme(appearance = settings, preview = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ContentOverrideItem(
                            rule = rule("Evening Song", "Example Artist", "ALWAYS_MUSIC"),
                            onDelete = {}
                        )
                        ContentOverrideItem(
                            rule = rule("Example Podcast", "", "NON_MUSIC"),
                            onDelete = {}
                        )
                    }
                }
            }
        }
    }

    private fun rule(title: String, artist: String, type: String) = ManualContentMark(
        targetTrackId = 0,
        patternType = if (artist.isBlank()) "TITLE" else "TITLE_ARTIST",
        originalTitle = title,
        originalArtist = artist,
        patternValue = title,
        contentType = type,
        markedAt = 0
    )
}
