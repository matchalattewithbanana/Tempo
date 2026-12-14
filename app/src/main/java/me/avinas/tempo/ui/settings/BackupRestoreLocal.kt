@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSwitchRow
import me.avinas.tempo.ui.components.SettingsSectionHeader

/** A narrow phone or large accessibility text gets a full-width action button. */
internal fun backupActionsStack(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 440f || fontScale >= 1.3f

/** Device backup actions remain separate from Google's authentication state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalBackupSection(
    uiState: BackupRestoreUiState,
    onToggleLocalImages: (Boolean) -> Unit,
    onChooseAutoBackupFolder: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit
) {
    SettingsSectionHeader(stringResource(R.string.backup_restore_local_backup_header))
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column {
            LocalBackupActionRow(
                title = stringResource(R.string.backup_restore_folder_title),
                supporting = stringResource(R.string.backup_restore_folder_desc),
                buttonLabel = stringResource(R.string.backup_restore_choose_folder),
                icon = Icons.Default.FolderOpen,
                primary = false,
                onClick = onChooseAutoBackupFolder
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TempoSwitchRow(
                title = stringResource(R.string.backup_restore_include_local_images),
                subtitle = if (uiState.localImageCount > 0) {
                    stringResource(
                        R.string.backup_restore_local_images_desc,
                        uiState.localImageCount, uiState.localImageSizeFormatted
                    )
                } else {
                    stringResource(R.string.backup_restore_no_local_images)
                },
                checked = uiState.includeLocalImages,
                onCheckedChange = onToggleLocalImages
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LocalBackupActionRow(
                title = stringResource(R.string.backup_restore_export_device),
                supporting = stringResource(R.string.backup_restore_estimated_size,
                    uiState.estimatedExportSizeFormatted),
                buttonLabel = stringResource(R.string.backup_restore_export_button),
                icon = Icons.Default.Save,
                primary = true,
                onClick = onExport
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LocalBackupActionRow(
                title = stringResource(R.string.backup_restore_import_device),
                supporting = stringResource(R.string.backup_restore_import_file_desc),
                buttonLabel = stringResource(R.string.backup_restore_import_button),
                icon = Icons.Default.FolderOpen,
                primary = false,
                onClick = onImport
            )
        }
    }
}

/**
 * One responsive action pattern for choose-folder, export and import.
 * Buttons never steal the width needed for the supporting description.
 */
@Composable
private fun LocalBackupActionRow(
    title: String,
    supporting: String,
    buttonLabel: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = backupActionsStack(
            maxWidth.value,
            androidx.compose.ui.platform.LocalDensity.current.fontScale
        )
        if (stacked) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LocalBackupActionDescription(title, supporting)
                LocalBackupActionButton(buttonLabel, icon, primary, true, onClick)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    LocalBackupActionDescription(title, supporting)
                }
                LocalBackupActionButton(buttonLabel, icon, primary, false, onClick)
            }
        }
    }
}

@Composable
private fun LocalBackupActionDescription(title: String, supporting: String) {
    Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    Spacer(Modifier.height(4.dp))
    Text(
        supporting,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun LocalBackupActionButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    fullWidth: Boolean,
    onClick: () -> Unit
) {
    val modifier = Modifier.heightIn(min = 48.dp)
        .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
    if (primary) {
        Button(onClick = onClick, modifier = modifier, shapes = ButtonDefaults.shapes()) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier, shapes = ButtonDefaults.shapes()) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    }
}

@Composable
internal fun BackupTipsCard() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = scheme.secondary,
                    contentColor = scheme.onSecondary
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Lightbulb, contentDescription = null,
                            modifier = Modifier.size(22.dp))
                    }
                }
                Text(
                    stringResource(R.string.backup_restore_tips_title),
                    style = MaterialTheme.typography.titleMediumEmphasized
                )
            }
            Text(
                "• Google Drive backups are stored in your Drive account\n" +
                    "• Only the 5 most recent backups are kept\n" +
                    "• Album art from streaming services will be re-downloaded\n" +
                    "• Local album art is only included if toggled on",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSecondaryContainer,
                lineHeight = MaterialTheme.typography.bodySmall.lineHeight * 1.3
            )
        }
    }
}

@Composable
internal fun DataStatItem(
    icon: ImageVector,
    count: Int,
    label: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    shape = MaterialTheme.shapes.medium
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = formatCount(count),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatCount(count: Int): String {
    return when {
        count >= 1000 -> String.format(java.util.Locale.US, "%.1fK", count / 1000.0)
        else -> count.toString()
    }
}
