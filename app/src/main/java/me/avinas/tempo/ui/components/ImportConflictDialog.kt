package me.avinas.tempo.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.designsystem.TempoDialogAlternative

/** Only an explicit press on Replace may update an existing record. */
@Composable
internal fun ImportConflictDialog(
    onCancel: () -> Unit,
    onSkip: () -> Unit,
    onReplace: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.settings_import_options),
    details: String = stringResource(R.string.settings_import_conflict_msg)
) {
    val explanation = stringResource(R.string.backup_restore_duplicate_explanation)
    TempoConfirmationDialog(
        modifier = modifier,
        title = title,
        message = listOf(details, explanation).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.settings_skip_duplicates),
        cancelLabel = stringResource(R.string.settings_cancel),
        onConfirm = onSkip,
        onDismiss = onCancel,
        alternative = TempoDialogAlternative(
            label = stringResource(R.string.settings_replace_existing),
            onClick = onReplace
        )
    )
}
