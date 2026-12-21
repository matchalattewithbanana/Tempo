package me.avinas.tempo.ui.imports

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoConfirmationDialog

internal enum class ImportStep(@get:StringRes val title: Int) {
    PROVIDER(R.string.import_step_provider),
    SOURCE(R.string.import_step_source),
    PREVIEW(R.string.import_step_preview),
    CONFIRM(R.string.import_step_confirm),
    PROGRESS(R.string.import_step_progress),
    RESULT(R.string.import_step_result)
}

@Composable
internal fun ImportStepHeading(step: ImportStep, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            text = stringResource(
                R.string.import_step_count,
                step.ordinal + 1,
                ImportStep.entries.size
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(step.title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium
        )
    }
}

/** A selected source stays read-only until the listener explicitly confirms. */
@Composable
internal fun rememberImportReview(): (Int?, () -> Unit) -> Unit {
    var pending by remember { mutableStateOf<ImportReview?>(null) }
    pending?.let { review ->
        val explanation = stringResource(R.string.import_review_explanation)
        val message = if (review.fileCount == null) {
            explanation
        } else {
            val selection = pluralStringResource(
                R.plurals.import_review_files,
                review.fileCount,
                review.fileCount
            )
            listOf(selection, explanation).joinToString("\n\n")
        }
        TempoConfirmationDialog(
            title = stringResource(R.string.import_step_confirm),
            message = message,
            confirmLabel = stringResource(R.string.import_step_progress_action),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                val start = pending?.start
                pending = null
                start?.invoke()
            },
            onDismiss = { pending = null }
        )
    }
    return remember { { files, start -> pending = ImportReview(files, start) } }
}

private data class ImportReview(val fileCount: Int?, val start: () -> Unit)

@Composable
internal fun ImportSelectionPreview(
    fileCount: Int,
    onReview: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(pluralStringResource(R.plurals.import_review_files, fileCount, fileCount))
        androidx.compose.material3.Button(onClick = onReview) {
            Text(stringResource(R.string.common_continue))
        }
        androidx.compose.material3.TextButton(onClick = onClear) {
            Text(stringResource(R.string.common_cancel))
        }
    }
}
