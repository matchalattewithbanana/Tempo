package me.avinas.tempo.ui.settings

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup

@Composable
internal fun ConnectionsSettingsSection(
    state: LazyListState,
    uiState: SettingsUiState,
    spotifyConnected: Boolean,
    onSpotify: () -> Unit,
    batteryLevel: Int,
    isBatteryCritical: Boolean,
    onNavigate: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsSectionList(
        state = state,
        section = SettingsSection.CONNECTIONS,
        subtitle = stringResource(
            if (spotifyConnected) {
                R.string.settings_spotify_active
            } else if (uiState.isLastFmConnected) {
                R.string.settings_lastfm_active
            } else {
                R.string.settings_no_accounts
            }
        ),
        modifier = modifier
    ) {
        item(key = SettingsGroup.CONNECTIONS_SERVICES.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_connected_accounts), first = true)
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = if (uiState.isLastFmConnected) {
                        stringResource(
                            R.string.settings_lastfm_connected,
                            uiState.lastFmUsername
                                ?: stringResource(R.string.settings_account_connected)
                        )
                    } else {
                        stringResource(R.string.settings_import_lastfm)
                    },
                    subtitle = if (uiState.isLastFmConnected) {
                        when (uiState.lastFmSyncFrequency) {
                            "DAILY" -> stringResource(R.string.settings_lastfm_sync_daily)
                            "WEEKLY" -> stringResource(R.string.settings_lastfm_sync_weekly)
                            else -> stringResource(R.string.settings_lastfm_import_complete)
                        }
                    } else {
                        stringResource(R.string.settings_import_lastfm_desc)
                    },
                    onClick = { onNavigate(SettingsDestination.LASTFM_IMPORT) }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_spotify_service_title),
                    subtitle = stringResource(
                        if (spotifyConnected) {
                            R.string.settings_spotify_service_connected
                        } else {
                            R.string.settings_spotify_service_disconnected
                        }
                    ),
                    onClick = onSpotify
                )
            }
        }

        item(key = SettingsGroup.CONNECTIONS_DESKTOP.itemKey) {
            TempoSettingsHeading(stringResource(R.string.desktop_link_section_header))
            TempoSettingsGroup {
                if (isBatteryCritical) {
                    TempoSettingsOption(
                        title = stringResource(
                            R.string.settings_desktop_battery_critical,
                            batteryLevel
                        ),
                        textColor = MaterialTheme.colorScheme.error,
                        onClick = { onNavigate(SettingsDestination.DESKTOP) }
                    )
                }
                TempoSettingsOption(
                    title = stringResource(R.string.desktop_link_settings_title),
                    subtitle = stringResource(R.string.desktop_link_settings_subtitle),
                    onClick = { onNavigate(SettingsDestination.DESKTOP) }
                )
            }
        }
    }
}
