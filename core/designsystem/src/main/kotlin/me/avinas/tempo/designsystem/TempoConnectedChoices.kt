package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

/** Pure, shared layout policy; large type and narrow content use fewer choices per row. */
fun tempoConnectedChoiceColumns(widthDp: Int, fontScale: Float, optionCount: Int): Int {
    require(optionCount >= 0)
    if (optionCount == 0) return 1
    val max = when {
        widthDp < 240 || fontScale >= 1.5f -> 1
        widthDp < 360 || fontScale >= 1.3f -> 2
        widthDp >= 600 && fontScale < 1.2f -> 5
        else -> 3
    }
    return (if (optionCount == 4 && max == 3) 2 else max).coerceAtMost(optionCount)
}

/** Immutable snapshot: callers cannot mutate labels after construction. */
@Immutable
class TempoChoiceLabels(labels: List<String>) {
    private val values = labels.toList()
    val size: Int get() = values.size

    operator fun get(index: Int): String = values[index]

    override fun equals(other: Any?): Boolean = other is TempoChoiceLabels && values == other.values

    override fun hashCode(): Int = values.hashCode()
}

/** Single-choice group with stable, indexed selection and localized labels. */
@Composable
fun TempoConnectedChoiceGroup(
    options: TempoChoiceLabels,
    selectedIndex: Int,
    onSelectedIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (options.size == 0) return

    val widthDp = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val contentWidthDp = if (constraints.hasBoundedWidth) maxWidth.value.toInt() else widthDp
        val columns = tempoConnectedChoiceColumns(contentWidthDp, fontScale, options.size)
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(TempoSpacing.tiny)
        ) {
            for (rowStart in 0 until options.size step columns) {
                val rowSize = minOf(columns, options.size - rowStart)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        ButtonGroupDefaults.ConnectedSpaceBetween
                    )
                ) {
                    for (index in 0 until rowSize) {
                        val optionIndex = rowStart + index
                        val isSelected = optionIndex == selectedIndex
                        ToggleButton(
                            checked = isSelected,
                            enabled = enabled,
                            onCheckedChange = {
                                if (!isSelected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectedIndex(optionIndex)
                                }
                            },
                            shapes = when {
                                rowSize == 1 -> ToggleButtonShapes(
                                    shape = ToggleButtonDefaults.shape,
                                    pressedShape = ToggleButtonDefaults.pressedShape,
                                    checkedShape = ToggleButtonDefaults.checkedShape
                                )
                                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                index == rowSize - 1 ->
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier.weight(1f)
                                .heightIn(min = TempoSpacing.touchTarget)
                                .semantics {
                                    role = Role.RadioButton
                                    this.selected = isSelected
                                }
                        ) {
                            Text(
                                text = options[optionIndex],
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
