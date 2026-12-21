package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Index and count refer to the visible group, including after filtering. */
@Composable
fun TempoListItem(
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier
            .padding(bottom = if (index == count - 1) 8.dp else 2.dp)
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button },
        leadingContent = leadingContent,
        supportingContent = { Text(subtitle) },
        trailingContent = trailingContent
    ) {
        Text(title)
    }
}
