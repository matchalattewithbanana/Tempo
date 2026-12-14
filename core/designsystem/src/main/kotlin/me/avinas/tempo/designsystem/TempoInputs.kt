package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction

/**
 * Text entry with a persistent label and optional validation message.
 * State and validation remain with the caller; all displayed strings are localized.
 */
@Composable
fun TempoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        enabled = enabled,
        singleLine = singleLine,
        isError = errorMessage != null,
        supportingText = if (errorMessage == null) {
            null
        } else {
            { Text(errorMessage) }
        },
        shape = MaterialTheme.shapes.medium
    )
}

/**
 * Query entry with an accessible clear action and explicit IME search.
 * Clearing never submits a search or changes focus.
 */
@Composable
fun TempoSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    label: String,
    clearLabel: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
    enabled: Boolean = true,
    onClose: (() -> Unit)? = null,
    closeLabel: String? = null
) {
    require((onClose == null) == (closeLabel == null))
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        leadingIcon = {
            if (onClose != null && closeLabel != null) {
                TempoIconAction(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    label = closeLabel,
                    onClick = onClose,
                    enabled = enabled
                )
            } else {
                Icon(imageVector = Icons.Filled.Search, contentDescription = null)
            }
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                TempoIconAction(
                    icon = Icons.Filled.Close,
                    label = clearLabel,
                    onClick = { onQueryChange("") },
                    enabled = enabled
                )
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        shape = MaterialTheme.shapes.large
    )
}
