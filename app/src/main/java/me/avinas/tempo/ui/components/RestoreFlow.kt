package me.avinas.tempo.ui.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.DriveBackupInfo
import me.avinas.tempo.data.importexport.ImportConflictStrategy
import me.avinas.tempo.ui.util.displayAbsoluteTimestamp
import me.avinas.tempo.utils.FormatUtils.formatBytes

/** Shared backup review. The owner of the screen runs the selected restore operation. */
@Composable
internal fun RestoreFlow(
    localSource: Uri?,
    cloudSource: DriveBackupInfo?,
    onCancelLocal: () -> Unit,
    onCancelCloud: () -> Unit,
    onRestoreLocal: (Uri, ImportConflictStrategy) -> Unit,
    onRestoreCloud: (DriveBackupInfo, ImportConflictStrategy) -> Unit,
    modifier: Modifier = Modifier,
    localTitle: String = stringResource(R.string.settings_import_options)
) {
    if (localSource != null) {
        ImportConflictDialog(
            modifier = modifier,
            title = localTitle,
            onCancel = onCancelLocal,
            onSkip = { onRestoreLocal(localSource, ImportConflictStrategy.SKIP) },
            onReplace = { onRestoreLocal(localSource, ImportConflictStrategy.REPLACE) }
        )
    } else if (cloudSource != null) {
        val date = stringResource(
            R.string.backup_restore_confirm_date,
            displayAbsoluteTimestamp(cloudSource.createdAt)
        )
        val size = stringResource(R.string.restore_backup_size, formatBytes(cloudSource.sizeBytes))
        val version = cloudSource.appVersion?.let {
            stringResource(R.string.settings_backup_app_version, it)
        }
        ImportConflictDialog(
            modifier = modifier,
            title = stringResource(R.string.tempo_restore_from_cloud),
            details = listOfNotNull(date, size, version).joinToString("\n"),
            onCancel = onCancelCloud,
            onSkip = { onRestoreCloud(cloudSource, ImportConflictStrategy.SKIP) },
            onReplace = { onRestoreCloud(cloudSource, ImportConflictStrategy.REPLACE) }
        )
    }
}
