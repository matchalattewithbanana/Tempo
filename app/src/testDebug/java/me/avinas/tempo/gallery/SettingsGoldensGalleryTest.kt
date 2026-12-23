package me.avinas.tempo.gallery

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsSectionHeader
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
class SettingsGoldensGalleryTest {
    @Test
    fun captureUpdatedReferences() {
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        for (tone in listOf(AppearanceTone.DARK, AppearanceTone.LIGHT)) {
            captureRoboImage(filePath = "$root/settings/goldens/$tone.png") {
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
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                                .padding(16.dp)
                        ) {
                            TempoSettingsSectionHeader(
                                stringResource(R.string.settings_about_resources),
                                MaterialTheme.colorScheme.primary
                            )
                            TempoSettingsGroup {
                                TempoSettingsRow(
                                    title = stringResource(R.string.settings_data_diagnostics),
                                    subtitle = stringResource(
                                        R.string.settings_data_diagnostics_desc
                                    ),
                                    onClick = {}
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
