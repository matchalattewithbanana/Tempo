package me.avinas.tempo.ui.settings

import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.os.LocaleListCompat
import me.avinas.tempo.R
import me.avinas.tempo.data.importexport.ImportConflictStrategy
import me.avinas.tempo.data.importexport.ImportExportProgress
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.designsystem.TempoCircularProgress
import me.avinas.tempo.designsystem.TempoLinearProgress
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.TempoTextField
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicy
import me.avinas.tempo.ui.components.TempoDialogBody
import me.avinas.tempo.ui.components.TempoDialogButtonRow
import me.avinas.tempo.ui.components.TempoDialogDangerButton
import me.avinas.tempo.ui.components.TempoDialogIcon
import me.avinas.tempo.ui.components.TempoDialogSecondaryButton
import me.avinas.tempo.ui.components.TempoDialogSurface
import me.avinas.tempo.ui.components.TempoDialogTitle
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoSurfaceDialog
import me.avinas.tempo.ui.theme.TextTertiary

internal enum class SettingsDialog {
    HISTORY_AUDIT,
    EDIT_NAME,
    LANGUAGE,
    COVER_SOURCE,
    CLEAR_DATA
}

@Composable
internal fun SettingsDialogs(
    activeDialog: SettingsDialog?,
    onDismissLocalDialog: () -> Unit,
    uiState: SettingsUiState,
    historyQuality: HistoryQualityUiState,
    languages: List<Pair<String, String>>,
    currentLocale: String,
    coverSourceOptions: List<Pair<AlbumArtSource?, String>>,
    importExportProgress: ImportExportProgress?,
    conflictDialogUri: Uri?,
    resetInProgress: Boolean,
    viewModel: SettingsViewModel
) {
    val reduceMotion = LocalAppearanceRuntimePolicy.current.reduceMotion
    var historyBackupConfirmed by rememberSaveable(activeDialog) { mutableStateOf(false) }
    var tempName by rememberSaveable(activeDialog, uiState.userName) {
        mutableStateOf(uiState.userName)
    }

    when (activeDialog) {
        SettingsDialog.HISTORY_AUDIT -> {
            val hasHistoryError = historyQuality.error != null
            AlertDialog(
                onDismissRequest = onDismissLocalDialog,
                title = { Text(stringResource(R.string.settings_history_accuracy_audit_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (historyQuality.isLoading) {
                            TempoCircularProgress(reduceMotion = reduceMotion)
                            Text(stringResource(R.string.settings_history_audit_checking))
                        } else if (hasHistoryError) {
                            Text(stringResource(R.string.error_generic))
                        } else {
                            Text(
                                stringResource(
                                    R.string.settings_history_audit_estimate_counts,
                                    historyQuality.apiEstimatedCount,
                                    historyQuality.reconstructedCount
                                )
                            )
                            Text(stringResource(R.string.settings_history_audit_api_explanation))
                            Text(
                                stringResource(
                                    R.string.settings_history_audit_duplicate_explanation,
                                    historyQuality.exactDuplicateCount
                                )
                            )
                            historyQuality.repairedDuplicatesCount?.let { removed ->
                                Text(
                                    pluralStringResource(
                                        R.plurals.settings_history_audit_duplicates_removed,
                                        removed,
                                        removed
                                    )
                                )
                            }
                            if (historyQuality.reconstructedCount > 0) {
                                Text(
                                    stringResource(
                                        R.string.settings_history_audit_reconstructed_explanation
                                    )
                                )
                            }
                            historyQuality.repairedCount?.let { repaired ->
                                Text(
                                    pluralStringResource(
                                        R.plurals.settings_history_audit_estimates_corrected,
                                        repaired,
                                        repaired
                                    )
                                )
                            }
                            val canCorrectEstimates =
                                historyQuality.apiEstimatedCount > 0 &&
                                    historyQuality.repairedCount == null
                            val canRemoveDuplicates =
                                historyQuality.exactDuplicateCount > 0 &&
                                    historyQuality.repairedDuplicatesCount == null
                            if (canCorrectEstimates || canRemoveDuplicates) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = TempoSpacing.touchTarget)
                                        .toggleable(
                                            value = historyBackupConfirmed,
                                            role = Role.Checkbox,
                                            onValueChange = { historyBackupConfirmed = it }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = historyBackupConfirmed,
                                        onCheckedChange = null
                                    )
                                    Text(
                                        stringResource(
                                            R.string.settings_history_audit_backup_confirmation
                                        )
                                    )
                                }
                            }
                            if (canCorrectEstimates) {
                                TextButton(
                                    enabled = historyBackupConfirmed,
                                    onClick = {
                                        if (historyBackupConfirmed) {
                                            historyBackupConfirmed = false
                                            viewModel.repairHistoryAfterBackupConfirmation()
                                        }
                                    }
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.settings_history_audit_correct_estimates
                                        )
                                    )
                                }
                            }
                            if (canRemoveDuplicates) {
                                TextButton(
                                    enabled = historyBackupConfirmed,
                                    onClick = {
                                        if (historyBackupConfirmed) {
                                            historyBackupConfirmed = false
                                            viewModel.repairExactDuplicatesAfterBackupConfirmation()
                                        }
                                    }
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.settings_history_audit_remove_duplicates
                                        )
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismissLocalDialog) {
                        Text(stringResource(R.string.common_done))
                    }
                },
                dismissButton = {
                    if (!historyQuality.isLoading && hasHistoryError) {
                        TextButton(
                            onClick = {
                                historyBackupConfirmed = false
                                viewModel.scanHistoryQuality()
                            }
                        ) { Text(stringResource(R.string.common_retry)) }
                    }
                }
            )
        }

        SettingsDialog.EDIT_NAME -> {
            Dialog(onDismissRequest = onDismissLocalDialog) {
                TempoDialogSurface {
                    TempoDialogIcon(
                        icon = TempoIcons.Edit,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 48
                    )
                    Spacer(modifier = Modifier.height(TempoSpacing.large))
                    TempoDialogTitle(text = stringResource(R.string.settings_update_name))
                    Spacer(modifier = Modifier.height(6.dp))
                    TempoDialogBody(text = stringResource(R.string.settings_name_dialog_body))
                    Spacer(modifier = Modifier.height(20.dp))
                    TempoTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = tempName,
                        onValueChange = { tempName = it },
                        label = stringResource(R.string.settings_display_name)
                    )
                    Spacer(modifier = Modifier.height(TempoSpacing.section))
                    TempoDialogButtonRow(
                        primaryText = stringResource(R.string.settings_save),
                        onPrimary = {
                            if (tempName.isNotBlank()) {
                                viewModel.updateUserName(tempName.trim())
                                onDismissLocalDialog()
                            }
                        },
                        secondaryText = stringResource(R.string.settings_cancel),
                        onSecondary = onDismissLocalDialog,
                        primaryEnabled = tempName.isNotBlank()
                    )
                }
            }
        }

        SettingsDialog.LANGUAGE -> {
            AlertDialog(
                onDismissRequest = onDismissLocalDialog,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                title = {
                    Text(
                        stringResource(R.string.settings_select_language),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()
                    ) {
                        languages.forEach { (langTag, langName) ->
                            val selectLanguage: () -> Unit = {
                                val localeList = LocaleListCompat.forLanguageTags(langTag)
                                onDismissLocalDialog()
                                AppCompatDelegate.setApplicationLocales(localeList)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .selectable(
                                        selected = currentLocale == langTag,
                                        onClick = selectLanguage,
                                        role = Role.RadioButton
                                    )
                                    .heightIn(min = TempoSpacing.touchTarget)
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = currentLocale == langTag,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(TempoSpacing.medium))
                                Text(
                                    text = langName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismissLocalDialog) {
                        Text(
                            stringResource(R.string.settings_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        SettingsDialog.COVER_SOURCE -> {
            AlertDialog(
                onDismissRequest = onDismissLocalDialog,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                title = {
                    Text(
                        stringResource(R.string.settings_cover_source_title),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()
                    ) {
                        Text(
                            stringResource(R.string.settings_cover_source_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        coverSourceOptions.forEach { (source, name) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .selectable(
                                        selected = source == uiState.preferredCoverSource,
                                        onClick = {
                                            viewModel.setPreferredCoverSource(source)
                                            onDismissLocalDialog()
                                        },
                                        role = Role.RadioButton
                                    )
                                    .heightIn(min = TempoSpacing.touchTarget)
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = source == uiState.preferredCoverSource,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(TempoSpacing.medium))
                                Text(
                                    name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismissLocalDialog) {
                        Text(
                            stringResource(R.string.settings_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        SettingsDialog.CLEAR_DATA -> {
            Dialog(
                onDismissRequest = { if (!resetInProgress) onDismissLocalDialog() },
                properties = DialogProperties(
                    dismissOnBackPress = !resetInProgress,
                    dismissOnClickOutside = !resetInProgress
                )
            ) {
                TempoDialogSurface {
                    TempoDialogIcon(
                        icon = TempoIcons.Trash,
                        tint = TempoError,
                        size = 48
                    )
                    Spacer(modifier = Modifier.height(TempoSpacing.large))
                    TempoDialogTitle(text = stringResource(R.string.settings_clear_data_title))
                    Spacer(modifier = Modifier.height(TempoSpacing.small))
                    TempoDialogBody(text = stringResource(R.string.settings_clear_data_msg))
                    Spacer(modifier = Modifier.height(TempoSpacing.section))
                    TempoDialogDangerButton(
                        text = stringResource(
                            if (resetInProgress) {
                                R.string.settings_clear_data_requesting
                            } else {
                                R.string.settings_clear_everything
                            }
                        ),
                        enabled = !resetInProgress,
                        onClick = viewModel::clearAllData,
                        icon = TempoIcons.Trash
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TempoDialogSecondaryButton(
                        text = stringResource(R.string.settings_cancel),
                        enabled = !resetInProgress,
                        onClick = onDismissLocalDialog
                    )
                }
            }
        }

        null -> Unit
    }

    importExportProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    stringResource(R.string.settings_processing),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = progress.phase,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(TempoSpacing.large))
                    if (progress.isIndeterminate) {
                        TempoCircularProgress(
                            reduceMotion = reduceMotion,
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        TempoLinearProgress(
                            reduceMotion = reduceMotion,
                            progress = { progress.percentage.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.extraSmall),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(TempoSpacing.small))
                        Text(
                            text = "${progress.current}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {}
        )
    }

    conflictDialogUri?.let { uri ->
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    stringResource(R.string.settings_import_options),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    stringResource(R.string.settings_import_conflict_msg),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.importData(uri, ImportConflictStrategy.REPLACE) }
                ) {
                    Text(
                        stringResource(R.string.settings_replace_existing),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    TextButton(onClick = viewModel::cancelImport) {
                        Text(
                            stringResource(R.string.settings_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { viewModel.importData(uri, ImportConflictStrategy.SKIP) }
                    ) {
                        Text(
                            stringResource(R.string.settings_skip_duplicates),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }
}
