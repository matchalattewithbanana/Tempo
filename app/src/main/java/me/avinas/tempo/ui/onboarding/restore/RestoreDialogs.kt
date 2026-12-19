package me.avinas.tempo.ui.onboarding.restore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.DateFormat
import java.util.Date
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.DriveBackupInfo
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoDialogBody
import me.avinas.tempo.ui.components.TempoDialogButtonRow
import me.avinas.tempo.ui.components.TempoDialogDangerButton
import me.avinas.tempo.ui.components.TempoDialogIcon
import me.avinas.tempo.ui.components.TempoDialogPrimaryButton
import me.avinas.tempo.ui.components.TempoDialogSurface
import me.avinas.tempo.ui.components.TempoDialogTitle
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator
import me.avinas.tempo.ui.util.observableLocale
import me.avinas.tempo.utils.FormatUtils.formatBytes

@Composable
internal fun RestoreProgressDialog(title: String, status: String? = null, progress: Float? = null) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        TempoDialogSurface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TempoDialogTitle(title)
                status?.let { TempoDialogBody(it) }
                if (progress == null) {
                    TempoCircularLoadingIndicator(strokeWidth = 2.dp)
                } else {
                    TempoLinearLoadingIndicator(modifier = Modifier.fillMaxWidth(), progress = {
                        progress
                    })
                }
            }
        }
    }
}

@Composable
internal fun RestoreConflictDialog(
    onCancel: () -> Unit,
    onSkip: () -> Unit,
    onReplace: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        TempoDialogSurface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TempoDialogTitle(stringResource(R.string.restore_options))
                TempoDialogBody(stringResource(R.string.restore_handle_conflicts))
                TempoDialogPrimaryButton(stringResource(R.string.restore_skip_dupes), onSkip)
                TempoDialogDangerButton(stringResource(R.string.restore_replace_all), onReplace)
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.restore_cancel))
                }
            }
        }
    }
}

@Composable
internal fun DriveRestoreConfirmationDialog(
    backup: DriveBackupInfo,
    onCancel: () -> Unit,
    onRestore: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        TempoDialogSurface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TempoDialogIcon(Icons.Default.CloudDownload, MaterialTheme.colorScheme.primary)
                TempoDialogTitle(stringResource(R.string.restore_this_backup))
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM, observableLocale())
                    .format(Date(backup.createdAt))
                TempoDialogBody(stringResource(R.string.restore_backup_date, date))
                TempoDialogBody(
                    stringResource(R.string.restore_backup_size, formatBytes(backup.sizeBytes))
                )
                TempoDialogButtonRow(
                    primaryText = stringResource(R.string.restore_restore),
                    onPrimary = onRestore,
                    secondaryText = stringResource(R.string.restore_cancel),
                    onSecondary = onCancel
                )
            }
        }
    }
}
