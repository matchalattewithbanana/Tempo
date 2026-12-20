package me.avinas.tempo.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.repository.ArtistManualFields
import me.avinas.tempo.data.repository.ManualField

internal fun parseManualDuration(value: String): Long? {
    val text = value.trim()
    if (!text.matches(Regex("[0-9]+([.,][0-9]{1,3})?"))) return null
    return runCatching { BigDecimal(text.replace(',', '.')).movePointRight(3).longValueExact() }
        .getOrNull()?.takeIf { it > 0L }
}

@Composable
internal fun TrackDurationEditorDialog(
    original: Track,
    busy: Boolean,
    failed: Boolean,
    onSave: (ManualField<Long?>) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(original) {
        mutableStateOf(
            original.duration?.let {
                BigDecimal.valueOf(it, 3).stripTrailingZeros().toPlainString()
            }.orEmpty()
        )
    }
    var locked by remember(original) { mutableStateOf(original.durationManuallySet) }
    val millis = parseManualDuration(value)
    val valid = value.isBlank() || millis != null
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.manual_metadata_edit_duration)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = value, onValueChange = {
                        value = it
                        locked = true
                    },
                    label = { Text(stringResource(R.string.manual_metadata_duration_seconds)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, enabled = !busy, isError = !valid,
                    supportingText = {
                        if (!valid) Text(stringResource(R.string.manual_metadata_duration_invalid))
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                MetadataLockRow(locked, !busy, { locked = it })
                MetadataEditorFeedback(busy, failed)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(ManualField(millis, locked)) },
                enabled = !busy && valid
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.settings_cancel))
            }
        }
    )
}

@Composable
internal fun ArtistMetadataEditorDialog(
    original: Artist,
    busy: Boolean,
    failed: Boolean,
    onSave: (ArtistManualFields) -> Unit,
    onDismiss: () -> Unit
) {
    var genres by remember(original) { mutableStateOf(original.genres.joinToString("\n")) }
    var country by remember(original) { mutableStateOf(original.country.orEmpty()) }
    var type by remember(original) { mutableStateOf(original.artistType.orEmpty()) }
    var genresLocked by remember(original) { mutableStateOf(original.genresManuallySet) }
    var countryLocked by remember(original) { mutableStateOf(original.countryManuallySet) }
    var typeLocked by remember(original) { mutableStateOf(original.artistTypeManuallySet) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.manual_metadata_edit_artist)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    genres,
                    {
                        genres = it
                        genresLocked = true
                    },
                    label = { Text(stringResource(R.string.manual_metadata_genres)) },
                    minLines = 2,
                    maxLines = 5,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                MetadataLockRow(genresLocked, !busy, { genresLocked = it })
                OutlinedTextField(
                    country,
                    {
                        country = it
                        countryLocked = true
                    },
                    label = { Text(stringResource(R.string.manual_metadata_country)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                MetadataLockRow(countryLocked, !busy, { countryLocked = it })
                OutlinedTextField(
                    type,
                    {
                        type = it
                        typeLocked = true
                    },
                    label = { Text(stringResource(R.string.manual_metadata_artist_type)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                MetadataLockRow(typeLocked, !busy, { typeLocked = it })
                MetadataEditorFeedback(busy, failed)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val genreValues = if (genres == original.genres.joinToString("\n")) {
                    original.genres
                } else {
                    genres.lineSequence().map(
                        String::trim
                    ).filter(String::isNotEmpty).distinct().toList()
                }
                onSave(
                    ArtistManualFields(
                        ManualField(genreValues, genresLocked),
                        ManualField(
                            if (country ==
                                original.country.orEmpty()
                            ) {
                                original.country
                            } else {
                                country.trim().ifEmpty { null }
                            },
                            countryLocked
                        ),
                        ManualField(
                            if (type ==
                                original.artistType.orEmpty()
                            ) {
                                original.artistType
                            } else {
                                type.trim().ifEmpty { null }
                            },
                            typeLocked
                        )
                    )
                )
            }) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.settings_cancel))
            }
        }
    )
}

@Composable
private fun MetadataLockRow(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onChange
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.manual_metadata_keep_value))
    }
}

@Composable
private fun MetadataEditorFeedback(busy: Boolean, failed: Boolean) {
    Text(stringResource(R.string.manual_metadata_help), style = MaterialTheme.typography.bodySmall)
    if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    if (failed) {
        Text(
            stringResource(R.string.manual_metadata_save_error),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}
