package me.avinas.tempo.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoListItem
import me.avinas.tempo.ui.settings.SettingsDestination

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
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ImportStepHeading(ImportStep.PROVIDER)
            providers.forEachIndexed { index, provider ->
                TempoListItem(
                    title = stringResource(provider.titleRes),
                    subtitle = stringResource(provider.subtitleRes),
                    index = index,
                    count = providers.size,
                    onClick = { onChoose(provider) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
