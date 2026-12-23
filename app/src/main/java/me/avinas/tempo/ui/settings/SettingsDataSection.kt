package me.avinas.tempo.ui.settings

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.text.DateFormat
import java.util.Date
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.BackupSettings
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsToggle

@Composable
internal fun DataSettingsSection(
    state: LazyListState,
    uiState: SettingsUiState,
    onSetAnalyticsEnabled: (Boolean) -> Unit,
    onResetAnalyticsId: () -> Unit,
    backupOverview: BackupSettings,
    selectedCoverSourceName: String,
    onNavigate: (SettingsDestination) -> Unit,
    onOpenHistoryAudit: () -> Unit,
    onSelectCoverSource: () -> Unit,
    onClearData: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsSectionList(
        state = state,
        section = SettingsSection.DATA,
        subtitle = stringResource(backupOverview.statusLabel()),
        modifier = modifier
    ) {
        item(key = SettingsGroup.DATA_BACKUPS.itemKey) {
            TempoSettingsHeading(
                stringResource(R.string.settings_data_backup_section),
                first = true
            )
            val backupStatus = backupOverview.statusLabel()
            val backupSubtitle = backupOverview.lastBackupTime
                ?.takeIf { it > 0L && it <= System.currentTimeMillis() }
                ?.let { timestamp ->
                    val formatted = DateFormat.getDateTimeInstance(
                        DateFormat.MEDIUM,
                        DateFormat.SHORT
                    ).format(Date(timestamp))
                    stringResource(R.string.settings_backup_overview_last_success, formatted)
                } ?: stringResource(backupStatus)
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_backup_restore),
                    subtitle = backupSubtitle,
                    onClick = { onNavigate(SettingsDestination.BACKUP) }
                )
            }
        }

        item(key = SettingsGroup.DATA_IMPORTS.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_import_history))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_import_history),
                    subtitle = stringResource(R.string.settings_import_providers),
                    onClick = { onNavigate(SettingsDestination.IMPORT_PROVIDERS) }
                )
            }
        }

        item(key = SettingsGroup.DATA_ACCURACY.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_history_tools))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_history_accuracy_audit_title),
                    subtitle = stringResource(R.string.settings_history_accuracy_audit_desc),
                    onClick = onOpenHistoryAudit
                )

                TempoSettingsOption(
                    title = stringResource(SettingsDestination.YOUR_DATA.titleRes),
                    subtitle = stringResource(SettingsDestination.YOUR_DATA.subtitleRes),
                    onClick = { onNavigate(SettingsDestination.YOUR_DATA) }
                )

                TempoSettingsOption(
                    title = stringResource(SettingsDestination.ENRICHMENT_REPORT.titleRes),
                    subtitle = stringResource(
                        SettingsDestination.ENRICHMENT_REPORT.subtitleRes
                    ),
                    onClick = { onNavigate(SettingsDestination.ENRICHMENT_REPORT) }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_cover_source_title),
                    subtitle = selectedCoverSourceName,
                    onClick = onSelectCoverSource
                )
            }
        }

        if (uiState.analyticsConfigured) {
            item(key = SettingsGroup.DATA_PRIVACY.itemKey) {
                TempoSettingsHeading(stringResource(R.string.settings_privacy_controls))
                TempoSettingsGroup {
                    TempoSettingsToggle(
                        title = stringResource(R.string.settings_analytics_toggle),
                        subtitle = stringResource(R.string.settings_analytics_toggle_desc),
                        checked = uiState.analyticsEnabled,
                        onCheckedChange = onSetAnalyticsEnabled
                    )

                    TempoSettingsOption(
                        title = stringResource(R.string.settings_analytics_reset_id),
                        subtitle = stringResource(R.string.settings_analytics_reset_id_desc),
                        onClick = onResetAnalyticsId
                    )
                }
            }
        }

        item(key = SettingsGroup.DATA_RESET.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_data_reset_section))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_clear_all),
                    textColor = MaterialTheme.colorScheme.error,
                    onClick = onClearData
                )
            }
        }
    }
}
