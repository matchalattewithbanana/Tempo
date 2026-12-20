package me.avinas.tempo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.stats.TimeRange

/**
 * Responsive connected M3 Expressive button groups.
 *
 * Five periods are a compact single row only on larger screens. On phones,
 * render independent connected groups of 2–3 items instead of squeezing
 * labels and creating inaccessible tap targets. The selected TimeRange remains
 * controlled by the existing ViewModel; there is no duplicate local state.
 */
@Composable
fun TimePeriodSelector(
    selectedRange: TimeRange,
    onRangeSelected: (TimeRange) -> Unit,
    availableRanges: List<TimeRange> =
        listOf(TimeRange.THIS_MONTH, TimeRange.THIS_YEAR, TimeRange.ALL_TIME),
    modifier: Modifier = Modifier
) {
    if (availableRanges.isEmpty()) return

    val widthDp = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val contentWidthDp = if (constraints.hasBoundedWidth) maxWidth.value.toInt() else widthDp
        val maxPerRow = connectedChoiceColumns(contentWidthDp, fontScale, availableRanges.size)
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            availableRanges.chunked(maxPerRow).forEach { rowRanges ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        ButtonGroupDefaults.ConnectedSpaceBetween
                    )
                ) {
                    rowRanges.forEachIndexed { index, range ->
                        val label = periodLabel(range)
                        ToggleButton(
                            checked = range == selectedRange,
                            onCheckedChange = {
                                if (range != selectedRange) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRangeSelected(range)
                                }
                            },
                            shapes = when {
                                rowRanges.size == 1 -> ToggleButtonShapes(
                                    shape = ToggleButtonDefaults.shape,
                                    pressedShape = ToggleButtonDefaults.pressedShape,
                                    checkedShape = ToggleButtonDefaults.checkedShape
                                )
                                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                index == rowRanges.lastIndex ->
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .semantics {
                                    role = Role.RadioButton
                                    selected = range == selectedRange
                                }
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TimePeriodMenu(
    selectedRange: TimeRange,
    onRangeSelected: (TimeRange) -> Unit,
    availableRanges: List<TimeRange>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(
            onClick = { expanded = true },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(periodLabel(selectedRange), modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(4.dp))
            Icon(painterResource(R.drawable.material_symbol_expand_more), contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            availableRanges.forEach { range ->
                val isSelected = range == selectedRange
                DropdownMenuItem(
                    text = { Text(periodLabel(range)) },
                    trailingIcon = {
                        if (isSelected) {
                            Icon(
                                painterResource(R.drawable.material_symbol_check),
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.semantics { selected = isSelected },
                    onClick = {
                        expanded = false
                        if (!isSelected) onRangeSelected(range)
                    }
                )
            }
        }
    }
}

@Composable
private fun periodLabel(range: TimeRange): String = stringResource(
    when (range) {
        TimeRange.TODAY -> R.string.stats_share_period_today
        TimeRange.THIS_WEEK -> R.string.stats_range_week
        TimeRange.THIS_MONTH -> R.string.stats_range_month
        TimeRange.THIS_YEAR -> R.string.stats_range_year
        TimeRange.ALL_TIME -> R.string.stats_range_all_time
    }
)
