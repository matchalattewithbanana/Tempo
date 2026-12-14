package me.avinas.tempo.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.designsystem.TempoCircularProgress
import me.avinas.tempo.designsystem.TempoTextField
import me.avinas.tempo.ui.components.TempoDialogBody
import me.avinas.tempo.ui.components.TempoDialogButtonRow
import me.avinas.tempo.ui.components.TempoDialogIcon
import me.avinas.tempo.ui.components.TempoDialogSecondaryButton
import me.avinas.tempo.ui.components.TempoDialogSurface
import me.avinas.tempo.ui.components.TempoDialogTitle
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoWarning
import me.avinas.tempo.ui.theme.rememberReducedMotion

/**
 * Dialog for renaming an artist with merge detection for split artist fragments.
 */
@Composable
fun ArtistRenameDialog(
    currentName: String,
    artistId: Long,
    splitArtists: List<Artist>,
    isDetecting: Boolean,
    isRenaming: Boolean,
    renameSuccess: Boolean?,
    onDetectSplits: (String) -> Unit,
    onConfirmRenameAndMerge: (String, List<Long>) -> Unit,
    onConfirmRenameOnly: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val appearancePalette = LocalTempoPalette.current
    var newName by remember(artistId, currentName) { mutableStateOf(currentName) }
    var showMergeConfirmation by remember(artistId) { mutableStateOf(false) }

    // When split artists are detected, show the merge confirmation
    LaunchedEffect(splitArtists) {
        if (splitArtists.isNotEmpty()) {
            showMergeConfirmation = true
        }
    }

    // Auto-dismiss on success
    LaunchedEffect(renameSuccess) {
        if (renameSuccess == true) {
            onDismiss()
        }
    }

    Dialog(onDismissRequest = { if (!isRenaming) onDismiss() }) {
        TempoDialogSurface {
            if (!showMergeConfirmation) {
                // Step 1: Name input
                TempoDialogIcon(
                    icon = Icons.Default.Edit,
                    tint = appearancePalette.accent,
                    size = 48
                )

                Spacer(modifier = Modifier.height(16.dp))

                TempoDialogTitle(text = stringResource(R.string.details_rename_artist))

                Spacer(modifier = Modifier.height(8.dp))

                TempoDialogBody(
                    text = stringResource(R.string.details_rename_artist_help)
                )

                Spacer(modifier = Modifier.height(20.dp))

                TempoTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = stringResource(R.string.details_rename_artist_name),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDetecting && !isRenaming
                )

                Spacer(modifier = Modifier.height(20.dp))

                if (isDetecting || isRenaming) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularProgress(
                            reduceMotion = rememberReducedMotion(),
                            modifier = Modifier.size(22.dp),
                            color = appearancePalette.accent,
                            strokeWidth = 2.dp
                        )
                    }
                } else {
                    TempoDialogButtonRow(
                        primaryText = stringResource(R.string.details_rename_action),
                        onPrimary = {
                            val trimmed = newName.trim()
                            if (trimmed.isNotBlank() && trimmed != currentName) {
                                onDetectSplits(trimmed)
                            }
                        },
                        secondaryText = stringResource(R.string.common_cancel),
                        onSecondary = onDismiss,
                        primaryEnabled = newName.trim().isNotBlank() &&
                            newName.trim() != currentName
                    )
                }
            } else {
                // Step 2: Merge confirmation
                TempoDialogIcon(
                    icon = Icons.Default.Warning,
                    tint = TempoWarning,
                    size = 48
                )

                Spacer(modifier = Modifier.height(16.dp))

                TempoDialogTitle(text = stringResource(R.string.details_rename_split_detected))

                Spacer(modifier = Modifier.height(8.dp))

                TempoDialogBody(
                    text = stringResource(R.string.details_rename_split_explanation, newName)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // List of split artists
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    splitArtists.forEach { artist ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .background(appearancePalette.surfaceSunken)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = appearancePalette.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TempoDialogBody(
                    text = stringResource(R.string.details_rename_merge_prompt, newName)
                )

                Spacer(modifier = Modifier.height(20.dp))

                if (isRenaming) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularProgress(
                            reduceMotion = rememberReducedMotion(),
                            modifier = Modifier.size(22.dp),
                            color = appearancePalette.accent,
                            strokeWidth = 2.dp
                        )
                    }
                } else {
                    TempoDialogButtonRow(
                        primaryText = stringResource(R.string.details_rename_merge_action),
                        onPrimary = {
                            onConfirmRenameAndMerge(
                                newName.trim(),
                                splitArtists.map { it.id }
                            )
                        },
                        secondaryText = stringResource(R.string.details_rename_only_action),
                        onSecondary = { onConfirmRenameOnly(newName.trim()) }
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    TempoDialogSecondaryButton(
                        text = stringResource(R.string.common_back),
                        onClick = { showMergeConfirmation = false }
                    )
                }
            }

            // Error state
            if (renameSuccess == false) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.details_rename_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = TempoError,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
