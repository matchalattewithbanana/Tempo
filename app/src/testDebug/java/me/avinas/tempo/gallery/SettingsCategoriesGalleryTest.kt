package me.avinas.tempo.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.data.drive.BackupSettings
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearancePreviewPanel
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceSettingsHeading
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.settings.AboutSettingsSection
import me.avinas.tempo.ui.settings.ConnectionsSettingsSection
import me.avinas.tempo.ui.settings.DataSettingsSection
import me.avinas.tempo.ui.settings.GeneralSettingsSection
import me.avinas.tempo.ui.settings.SettingsOverview
import me.avinas.tempo.ui.settings.SettingsUiState
import me.avinas.tempo.ui.settings.TrackingSettingsSection
import me.avinas.tempo.ui.theme.TempoTheme
import me.avinas.tempo.utils.OemBackgroundHelper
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
class SettingsCategoriesGalleryTest {
    @Test
    fun categories() {
        val presets =
            listOf(AppearancePreset.ABYSS, AppearancePreset.AURORA, AppearancePreset.EMBER)
        for (preset in presets) {
            for (tone in listOf(AppearanceTone.LIGHT, AppearanceTone.DARK)) {
                for (scale in listOf(100, 150, 200)) {
                    capture(preset, tone, scale, "en")
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "en-rXA-w360dp-h800dp-mdpi")
    fun expandedEnglish() {
        capture(AppearancePreset.ABYSS, AppearanceTone.LIGHT, 200, "en-XA")
    }

    private fun capture(
        preset: AppearancePreset,
        tone: AppearanceTone,
        scale: Int,
        locale: String
    ) {
        val root = requireNotNull(System.getProperty("tempo.galleryOutput"))
        val appearance = AppearanceSettings(preset, tone, reduceMotion = true)
        val pages = listOf("tracking", "connections", "data", "general", "about", "appearance")
        for (page in if (locale == "en") pages else pages + "overview") {
            val path = "$root/settings/$page/$preset/$tone/${locale}_$scale.png"
            captureRoboImage(filePath = path) {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, scale / 100f),
                    LocalAppearanceRuntimePolicyOverride provides
                        AppearanceRuntimePolicy(reduceMotion = true)
                ) {
                    TempoTheme(appearance = appearance, preview = true) {
                        Surface { Category(page, appearance) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Category(page: String, appearance: AppearanceSettings) {
        val state = rememberLazyListState()
        val ui = SettingsUiState()
        when (page) {
            "tracking" -> TrackingSettingsSection(
                state = state,
                uiState = ui,
                onLowBatteryPause = {},
                onMergeVersions = {},
                onToggleFilterPodcasts = {},
                onToggleFilterAudiobooks = {},
                onToggleExtendedAudioAnalysis = {},
                onToggleAudioWifiOnly = {},
                spotifyBroadcastEnabled = false,
                onSpotifyBroadcastEnabledChange = {},
                notificationListenerGranted = false,
                trackingHeartbeat = null,
                trackingStatusCheckedAt = 1L,
                batteryLevel = 88,
                isXiaomiDevice = false,
                autostartState = OemBackgroundHelper.AutostartState.UNKNOWN,
                onNavigate = {}
            )
            "general" -> GeneralSettingsSection(
                state = state,
                uiState = ui,
                onRemoveProfileImage = {},
                onToggleDailySummary = {},
                onToggleWeeklyRecap = {},
                onToggleDailyChallenges = {},
                onToggleAchievements = {},
                onToggleGamificationEnabled = {},
                onToggleHideStreaks = {},
                currentLanguageSubtitle = "English",
                onEditName = {},
                onPickProfileImage = {},
                onSelectLanguage = {}
            )
            "data" -> DataSettingsSection(
                state = state,
                uiState = ui,
                onSetAnalyticsEnabled = {},
                onResetAnalyticsId = {},
                backupOverview = BackupSettings(),
                selectedCoverSourceName = "Spotify",
                onNavigate = {},
                onOpenHistoryAudit = {},
                onSelectCoverSource = {},
                onClearData = {}
            )
            "about" -> AboutSettingsSection(state, "1.0", {})
            "connections" -> ConnectionsSettingsSection(state, ui, false, {}, 88, false, {})
            "appearance" -> Column(Modifier.padding(TempoSpacing.large)) {
                AppearanceSettingsHeading(appearance, false) {}
                AppearancePreviewPanel(appearance, false)
            }
            "overview" -> SettingsOverview("", {
            }, state, {}, {}, {}, true, false, false, true, false)
            else -> error(page)
        }
    }
}
