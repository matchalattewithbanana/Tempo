package me.avinas.tempo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.designsystem.TempoChoiceLabels
import me.avinas.tempo.designsystem.TempoConnectedChoiceGroup

/** Adapts existing time-range callers to the shared, responsive choice group. */
@Composable
fun TimePeriodSelector(
    selectedRange: TimeRange,
    onRangeSelected: (TimeRange) -> Unit,
    availableRanges: List<TimeRange> = listOf(
        TimeRange.THIS_MONTH,
        TimeRange.THIS_YEAR,
        TimeRange.ALL_TIME
    ),
    modifier: Modifier = Modifier
) {
    TempoConnectedChoiceGroup(
        options = TempoChoiceLabels(availableRanges.map { periodLabel(it) }),
        selectedIndex = availableRanges.indexOf(selectedRange),
        onSelectedIndex = { onRangeSelected(availableRanges[it]) },
        modifier = modifier
    )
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
