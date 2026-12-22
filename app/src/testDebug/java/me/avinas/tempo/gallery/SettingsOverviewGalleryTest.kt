package me.avinas.tempo.gallery

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.settings.SettingsOverview
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    qualifiers = "en-rUS-w360dp-h800dp-mdpi",
    application = GalleryTestApplication::class
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsOverviewGalleryTest {
    @Test
    fun overview() {
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        val presets =
            listOf(AppearancePreset.ABYSS, AppearancePreset.AURORA, AppearancePreset.EMBER)
        for (preset in presets) {
            for (tone in listOf(AppearanceTone.LIGHT, AppearanceTone.DARK)) {
                for (scale in listOf(100, 150, 200)) {
                    val path = "$root/settings/overview/$preset/$tone/after_$scale.png"
                    captureRoboImage(filePath = path) {
                        CompositionLocalProvider(
                            LocalDensity provides
                                Density(LocalDensity.current.density, scale / 100f),
                            LocalAppearanceRuntimePolicyOverride provides
                                AppearanceRuntimePolicy(reduceMotion = true)
                        ) {
                            TempoTheme(
                                appearance = AppearanceSettings(preset, tone, reduceMotion = true),
                                preview = true
                            ) {
                                Surface {
                                    SettingsOverview(
                                        query = "",
                                        onQueryChange = {},
                                        listState = rememberLazyListState(),
                                        onSectionSelected = {},
                                        onSettingSelected = {},
                                        onNavigate = {},
                                        gamificationEnabled = true,
                                        analyticsConfigured = false,
                                        spotifyConnected = false,
                                        spotifyAccountLoaded = true,
                                        isXiaomiDevice = false,
                                        version = "1.0"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
