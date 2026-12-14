package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

enum class TempoActionPriority { PRIMARY, SECONDARY, TERTIARY }

/**
 * A labelled action with semantic emphasis. While busy, it retains its label and cannot
 * invoke another action. Callers provide localized labels, including any busy-state copy.
 */
@Composable
fun TempoActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    priority: TempoActionPriority = TempoActionPriority.PRIMARY,
    enabled: Boolean = true,
    busy: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val available = enabled && !busy
    val content: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (busy) {
                TempoCircularProgress(
                    reduceMotion = true,
                    modifier = Modifier.size(TempoSpacing.large),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(TempoSpacing.small))
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(TempoSpacing.large)
                )
                Spacer(Modifier.width(TempoSpacing.small))
            }
            Text(text = label)
        }
    }
    val actionModifier = Modifier.sizeIn(
        minWidth = TempoSpacing.touchTarget,
        minHeight = TempoSpacing.touchTarget
    ).then(modifier)
    when (priority) {
        TempoActionPriority.PRIMARY -> Button(
            onClick = onClick,
            modifier = actionModifier,
            enabled = available,
            shape = MaterialTheme.shapes.large,
            content = { content() }
        )
        TempoActionPriority.SECONDARY -> FilledTonalButton(
            onClick = onClick,
            modifier = actionModifier,
            enabled = available,
            shape = MaterialTheme.shapes.large,
            content = { content() }
        )
        TempoActionPriority.TERTIARY -> OutlinedButton(
            onClick = onClick,
            modifier = actionModifier,
            enabled = available,
            shape = MaterialTheme.shapes.large,
            content = { content() }
        )
    }
}

/** Unlike decorative icons, a standalone icon action always requires a spoken label. */
@Composable
fun TempoIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    require(label.isNotBlank()) { "A standalone icon action requires a localized label." }
    IconButton(
        onClick = onClick,
        modifier = Modifier.sizeIn(
            minWidth = TempoSpacing.touchTarget,
            minHeight = TempoSpacing.touchTarget
        ).then(modifier),
        enabled = enabled
    ) {
        Icon(imageVector = icon, contentDescription = label)
    }
}
