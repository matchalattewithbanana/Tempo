package me.avinas.tempo.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsHeader
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsSectionHeader
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.TempoStatus
import me.avinas.tempo.designsystem.TempoStatusChip
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.components.SettingsOption
import me.avinas.tempo.ui.components.SettingsSectionHeader
import me.avinas.tempo.ui.components.SettingsSwitch
import me.avinas.tempo.ui.components.tempoTileSwatch
import me.avinas.tempo.ui.settings.SettingsSection
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    qualifiers = "en-rUS-w360dp-h1200dp-mdpi",
    application = GalleryTestApplication::class
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsComparisonTest {
    @Test
    fun compare() {
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        for (tone in listOf(AppearanceTone.LIGHT, AppearanceTone.DARK)) {
            for (scale in listOf(100, 150, 200)) {
                for (version in listOf("before", "after")) {
                    captureRoboImage(filePath = "$root/settings/$tone/${version}_$scale.png") {
                        val density = Density(LocalDensity.current.density, scale / 100f)
                        CompositionLocalProvider(
                            LocalDensity provides density,
                            LocalAppearanceRuntimePolicyOverride provides
                                AppearanceRuntimePolicy(reduceMotion = true)
                        ) {
                            TempoTheme(
                                appearance = AppearanceSettings(tone = tone, reduceMotion = true),
                                preview = true
                            ) {
                                Surface {
                                    Column(Modifier.fillMaxWidth().padding(TempoSpacing.large)) {
                                        Sample(version == "before")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Sample(before: Boolean) {
        val section = SettingsSection.TRACKING
        val swatch = tempoTileSwatch(section.tone)
        val heading = stringResource(R.string.settings_tracking_access_status)
        val title = stringResource(R.string.settings_health_last_signal)
        val subtitle = stringResource(R.string.settings_health_just_now)
        val toggle = stringResource(R.string.settings_notifications)
        if (before) {
            SettingsSectionHeader(heading)
            me.avinas.tempo.ui.components.TempoSettingsGroup {
                Column {
                    SettingsOption(title, subtitle)
                    HorizontalDivider()
                    SettingsSwitch(toggle, checked = true) {}
                }
            }
        } else {
            TempoSettingsHeader(
                stringResource(section.titleRes),
                stringResource(section.descriptionRes),
                section.icon,
                swatch.iconContainer,
                swatch.foreground
            ) { TempoStatusChip(TempoStatus.OK, stringResource(R.string.common_ok)) }
            TempoSettingsSectionHeader(heading, swatch.iconContainer, first = true)
            TempoSettingsGroup {
                TempoSettingsRow(title, subtitle = subtitle)
                TempoSettingsToggle(toggle, true, {})
            }
        }
    }
}
