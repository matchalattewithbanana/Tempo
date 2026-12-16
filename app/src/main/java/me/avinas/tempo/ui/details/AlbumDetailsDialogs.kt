@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.ui.components.LoadErrorNotice
import me.avinas.tempo.ui.components.TempoDialogBody
import me.avinas.tempo.ui.components.TempoDialogDangerButton
import me.avinas.tempo.ui.components.TempoDialogIcon
import me.avinas.tempo.ui.components.TempoDialogSecondaryButton
import me.avinas.tempo.ui.components.TempoDialogSurface
import me.avinas.tempo.ui.components.TempoDialogTitle
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TextQuaternary

/* Tempo · AlbumDetails · Editorial album listening profile.
 * Shares the SongDetails design language: art-as-atmosphere background,
 * collapsing header title, frosted top-bar actions, a conditioned
 * dominant-color accent and the Obsidian stat masthead — extended with
 * the album's track sheet and inline edit mode.
 */

@Composable
internal fun AddTrackToAlbumDialog(
    query: String,
    results: List<Track>,
    isSearching: Boolean,
    busy: Boolean = false,
    searchFailed: Boolean,
    onRetry: () -> Unit,
    artistName: String,
    onQueryChange: (String) -> Unit,
    onTrackSelected: (Track) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearancePalette = LocalTempoPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(appearancePalette.elevatedSurface)
                .border(
                    1.dp,
                    appearancePalette.border.copy(alpha = 0.45f),
                    MaterialTheme.shapes.extraLarge,
                )
                .padding(20.dp)
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.album_add_song_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = appearancePalette.onSurface,
                    )
                    IconButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GlassFrostSoft)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.album_close_cd),
                            tint = appearancePalette.mutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (artistName.isNotEmpty()) {
                        stringResource(R.string.album_add_song_desc, artistName)
                    } else {
                        stringResource(R.string.album_add_song_search)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = appearancePalette.mutedText,
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = query,
                    enabled = !busy,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.album_add_song_search)) },
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.material_symbol_search),
                            contentDescription = null,
                            tint = appearancePalette.mutedText,
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = appearancePalette.onSurface,
                        unfocusedTextColor = appearancePalette.onSurface,
                        cursorColor = appearancePalette.accent,
                        focusedBorderColor = appearancePalette.accent,
                        unfocusedBorderColor = TextQuaternary,
                    ),
                )
                Spacer(modifier = Modifier.height(16.dp))
                when {
                    isSearching || busy -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = appearancePalette.accent)
                        }
                    }

                    searchFailed -> LoadErrorNotice(
                        message = stringResource(R.string.album_track_search_failed),
                        onRetry = onRetry,
                    )

                    results.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.album_no_candidates),
                                color = appearancePalette.mutedText,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(items = results, key = { it.id }) { track ->
                                TrackSearchItem(track = track) { onTrackSelected(track) }
                            }
                        }
                    }
                }
            }
    }
}

@Composable
internal fun RemoveFromAlbumDialog(
    trackTitle: String,
    busy: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearancePalette = LocalTempoPalette.current
    Dialog(onDismissRequest = onDismiss) {
        TempoDialogSurface(modifier = modifier) {
            TempoDialogIcon(
                icon = TempoIcons.Trash,
                tint = TempoError,
                size = 48
            )
            Spacer(modifier = Modifier.height(16.dp))
            TempoDialogTitle(text = stringResource(R.string.album_remove_title))
            Spacer(modifier = Modifier.height(8.dp))
            TempoDialogBody(text = stringResource(R.string.album_remove_msg, trackTitle))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.album_remove_note),
                style = MaterialTheme.typography.bodySmall,
                color = appearancePalette.mutedText,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            TempoDialogDangerButton(
                text = stringResource(R.string.common_remove),
                onClick = { if (!busy) onConfirm() },
                icon = TempoIcons.Trash
            )
            Spacer(modifier = Modifier.height(6.dp))
            TempoDialogSecondaryButton(
                text = stringResource(R.string.common_cancel),
                onClick = { if (!busy) onDismiss() }
            )
            if (busy) TempoLinearLoadingIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun AlbumMetadataDialog(
    draft: AlbumMetadataDraft,
    busy: Boolean,
    lookingUp: Boolean,
    message: Int?,
    onDraftChange: (AlbumMetadataDraft) -> Unit,
    onFetch: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.album_edit_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { onDraftChange(draft.copy(title = it)) },
                    label = { Text(stringResource(R.string.album_metadata_title)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.year,
                    onValueChange = { onDraftChange(draft.copy(year = it, yearLocked = true)) },
                    label = { Text(stringResource(R.string.album_metadata_year)) },
                    enabled = !busy,
                    isError = !draft.isYearValid,
                    supportingText = {
                        if (!draft.isYearValid) {
                            Text(stringResource(R.string.album_metadata_invalid_year))
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = draft.yearLocked,
                        onCheckedChange = { onDraftChange(draft.copy(yearLocked = it)) },
                        enabled = !busy,
                    )
                    Text(stringResource(R.string.album_metadata_keep_manual_year))
                }
                OutlinedTextField(
                    value = draft.type,
                    onValueChange = { onDraftChange(draft.copy(type = it, typeLocked = true)) },
                    label = { Text(stringResource(R.string.album_metadata_type)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = draft.typeLocked,
                        onCheckedChange = { onDraftChange(draft.copy(typeLocked = it)) },
                        enabled = !busy,
                    )
                    Text(stringResource(R.string.album_metadata_keep_manual_type))
                }
                Text(
                    stringResource(R.string.album_metadata_manual_help),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onFetch, enabled = !busy && draft.title.isNotBlank()) {
                    Text(stringResource(R.string.album_metadata_fetch))
                }
                if (busy) TempoLinearLoadingIndicator(modifier = Modifier.fillMaxWidth())
                if (message != null) {
                    val isError = message == R.string.album_metadata_fetch_error ||
                        message == R.string.album_metadata_save_error ||
                        message == R.string.album_metadata_title_conflict
                    Text(
                        text = stringResource(message),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !busy && draft.isValid) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy || lookingUp) {
                val label = if (lookingUp) {
                    R.string.album_metadata_cancel_lookup
                } else {
                    R.string.settings_cancel
                }
                Text(stringResource(label))
            }
        },
    )
}
