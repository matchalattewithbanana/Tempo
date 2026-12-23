package me.avinas.tempo.ui.imports

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsHeader
import me.avinas.tempo.ui.components.tempoTileSwatch
import me.avinas.tempo.ui.settings.SettingsDestination
import me.avinas.tempo.ui.settings.SettingsSection
import me.avinas.tempo.ui.settings.SettingsSectionList
import me.avinas.tempo.ui.settings.TempoSettingsOption

private val providers = listOf(
    SettingsDestination.SPOTIFY_JSON_IMPORT,
    SettingsDestination.APPLE_MUSIC_IMPORT,
    SettingsDestination.DEEZER_IMPORT,
    SettingsDestination.YOUTUBE_MUSIC_IMPORT,
    SettingsDestination.LASTFM_IMPORT,
    SettingsDestination.MUSICOLET_IMPORT,
    SettingsDestination.EXTENSION_IMPORT
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportProviderPicker(
    onChoose: (SettingsDestination) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_import_history)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back)
                        )
                    }
                }
            )
        }
    ) { insets ->
        SettingsSectionList(
            state = rememberLazyListState(),
            section = SettingsSection.DATA,
            showHeader = false,
            modifier = Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())
        ) {
            item(key = "provider-picker") {
                val section = SettingsSection.DATA
                val tone = tempoTileSwatch(section.tone)
                TempoSettingsHeader(
                    title = stringResource(R.string.settings_import_history),
                    subtitle = stringResource(R.string.settings_import_providers),
                    icon = section.icon,
                    container = tone.iconContainer,
                    foreground = tone.foreground
                )
                ImportStepHeading(ImportStep.PROVIDER)
                TempoSettingsGroup {
                    providers.forEach { provider ->
                        TempoSettingsOption(
                            title = stringResource(provider.titleRes),
                            subtitle = stringResource(provider.subtitleRes),
                            onClick = { onChoose(provider) }
                        )
                    }
                }
            }
        }
    }
}
