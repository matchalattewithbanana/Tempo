package me.avinas.tempo.ui.settings

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.R
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.components.SettingsOption
import me.avinas.tempo.ui.components.SettingsSectionHeader
import me.avinas.tempo.ui.components.TempoSettingsGroup
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h400dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsGroupScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun settingsGroupInDarkTone() = capture(AppearanceTone.DARK, "dark")

    @Test
    fun settingsGroupInLightTone() = capture(AppearanceTone.LIGHT, "light")

    private fun capture(tone: AppearanceTone, label: String) {
        compose.setContent {
            TempoTheme(
                appearance = AppearanceSettings(tone = tone, reduceMotion = true),
                preview = true
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .testTag("about-group")
                        .background(MaterialTheme.colorScheme.background)
                        .padding(16.dp)
                ) {
                    SettingsSectionHeader(stringResource(R.string.settings_about_resources))
                    TempoSettingsGroup {
                        SettingsOption(
                            title = stringResource(R.string.settings_data_diagnostics),
                            subtitle = stringResource(R.string.settings_data_diagnostics_desc),
                            onClick = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("about-group")
            .captureRoboImage("src/test/screenshots/settings-about-$label.png")
    }
}
