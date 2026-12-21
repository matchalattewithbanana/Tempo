package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.window.DialogProperties

data class TempoDialogAlternative(
    val label: String,
    val onClick: () -> Unit
)

/**
 * A confirmation owned by the caller. Back and outside taps request dismissal;
 * confirmation does not implicitly dismiss or bypass an in-flight operation.
 */
@Composable
fun TempoConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    destructive: Boolean = false,
    alternative: TempoDialogAlternative? = null,
    supportingContent: @Composable () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = modifier,
        title = { Text(title) },
        text = {
            Column {
                Text(message)
                supportingContent()
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) {
                Text(
                    confirmLabel,
                    color = if (destructive && !busy) {
                        MaterialTheme.colorScheme.error
                    } else {
                        Color.Unspecified
                    }
                )
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (alternative != null) {
                    TextButton(onClick = alternative.onClick, enabled = !busy) {
                        Text(
                            alternative.label,
                            color = if (busy) Color.Unspecified else MaterialTheme.colorScheme.error
                        )
                    }
                }
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text(cancelLabel)
                }
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
        properties = DialogProperties(
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy
        )
    )
}

/**
 * Shared surface and dismissal contract. The caller controls visibility and
 * provides its own content; Material handles back, gestures and insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TempoModalSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = shape,
        sheetState = sheetState,
        containerColor = containerColor,
        contentColor = contentColor,
        dragHandle = dragHandle,
        content = content
    )
}
