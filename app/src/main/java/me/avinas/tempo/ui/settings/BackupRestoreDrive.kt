@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.BackupInterval
import me.avinas.tempo.data.drive.BackupSettings
import me.avinas.tempo.data.drive.BackupStatus
import me.avinas.tempo.data.drive.DriveBackupInfo
import me.avinas.tempo.data.drive.GoogleAccount
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.TempoDropdownMenu
import me.avinas.tempo.ui.components.TempoDropdownMenuItem
import me.avinas.tempo.ui.util.displayAbsoluteTimestamp
import me.avinas.tempo.ui.util.displayRelativeTimestamp
import me.avinas.tempo.utils.FormatUtils.formatBytes

/**
 * Dedicated Backup & Restore screen with Google Drive integration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoogleDriveSection(
    isSignedIn: Boolean,
    googleAccount: GoogleAccount?,
    driveBackups: List<DriveBackupInfo>,
    backupSettings: BackupSettings,
    driveOperation: DriveOperationState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onBackupNow: () -> Unit,
    onRestore: (DriveBackupInfo) -> Unit,
    onDelete: (DriveBackupInfo) -> Unit,
    onRefreshBackups: () -> Unit
) {
    TempoSettingsHeading(stringResource(R.string.backup_restore_google_drive_title))

    TempoSettingsGroup {
        if (!isSignedIn) {
            TempoSettingsOption(
                title = stringResource(R.string.restore_connect_google),
                subtitle = stringResource(R.string.settings_drive_backup_description),
                onClick = onSignIn
            )
        } else {
            // Signed in account info
            Row(
                modifier = Modifier
                    .fillMaxWidth().background(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.shapes.small
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Profile picture or placeholder
                if (googleAccount?.photoUrl != null) {
                    CachedAsyncImage(
                        imageUrl = googleAccount.photoUrl.toString(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = googleAccount?.email?.firstOrNull()?.uppercase() ?: "G",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = googleAccount?.displayName ?: "Google Account",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = googleAccount?.email ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TextButton(onClick = onSignOut, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(
                        stringResource(R.string.settings_sign_out),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // The primary action belongs beneath its status text. Keeping
            // them in one narrow Row squeezed the backup description down
            // to a few characters per line on compact phones.
            Column(
                modifier = Modifier.fillMaxWidth().background(
                    MaterialTheme.colorScheme.surfaceContainer,
                    MaterialTheme.shapes.small
                ).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_to_drive),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (backupSettings.lastBackupTime != null) {
                    Text(
                        text = stringResource(
                            R.string.settings_backup_overview_last_success,
                            displayRelativeTimestamp(
                                backupSettings.lastBackupTime,
                                includeTime = true
                            )
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(
                        when (backupSettings.lastBackupStatus) {
                            BackupStatus.NEVER -> R.string.settings_backup_overview_never
                            BackupStatus.SUCCESS -> R.string.settings_backup_overview_success
                            BackupStatus.FAILED -> R.string.settings_backup_overview_failed
                            BackupStatus.IN_PROGRESS ->
                                R.string.settings_backup_overview_running
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (backupSettings.lastBackupStatus == BackupStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = stringResource(R.string.settings_backup_status_shared_destination),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = onBackupNow,
                    enabled = driveOperation == DriveOperationState.Idle &&
                        backupSettings.isGoogleDriveEnabled,
                    shapes = ButtonDefaults.shapes()
                ) {
                    Icon(
                        Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.backup_restore_backup_now))
                }
            }

            // Backup history
            if (driveBackups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth().background(
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.shapes.small
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.backup_restore_drive_history_count,
                            driveBackups.size
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    IconButton(onClick = onRefreshBackups, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.settings_refresh_backups),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                driveBackups.forEach { backup ->
                    DriveBackupItem(
                        backup = backup,
                        onRestore = { onRestore(backup) },
                        onDelete = { onDelete(backup) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun AutomaticBackupSection(
    backupSettings: BackupSettings,
    onSetInterval: (BackupInterval) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit
) {
    TempoSettingsHeading(stringResource(R.string.backup_restore_automatic_backups_title))

    TempoSettingsGroup {
        var intervalExpanded by remember { mutableStateOf(false) }
        TempoSettingsRow(
            title = stringResource(R.string.backup_auto),
            subtitle = backupSettings.backupInterval.displayName,
            onClick = { intervalExpanded = true },
            trailing = {
                Box {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TempoDropdownMenu(
                        expanded = intervalExpanded,
                        onDismissRequest = { intervalExpanded = false }
                    ) {
                        BackupInterval.entries.forEach { interval ->
                            TempoDropdownMenuItem(
                                title = interval.displayName,
                                onClick = {
                                    onSetInterval(interval)
                                    intervalExpanded = false
                                },
                                isSelected = backupSettings.backupInterval == interval
                            )
                        }
                    }
                }
            }
        )

        TempoSettingsToggle(
            title = stringResource(R.string.backup_restore_drive_wifi_only),
            subtitle = stringResource(R.string.backup_restore_drive_wifi_desc),
            checked = backupSettings.wifiOnly,
            onCheckedChange = onSetWifiOnly
        )
    }
}

@Composable
private fun DriveBackupItem(backup: DriveBackupInfo, onRestore: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayAbsoluteTimestamp(backup.createdAt),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row {
                Text(
                    text = formatBytes(backup.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (backup.deviceName != null) {
                    Text(
                        text = stringResource(
                            R.string.backup_device_suffix,
                            backup.deviceName.orEmpty()
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row {
            IconButton(onClick = onRestore) {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = stringResource(R.string.restore_restore),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.history_delete_button),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
