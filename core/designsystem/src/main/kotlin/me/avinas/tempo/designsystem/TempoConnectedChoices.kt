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

/** Single-choice group with caller-owned selection and localized labels. */
@Composable
fun <T> TempoConnectedChoiceGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (options.isEmpty()) return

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
            options.chunked(columns).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        ButtonGroupDefaults.ConnectedSpaceBetween
                    )
                ) {
                    rowOptions.forEachIndexed { index, (value, label) ->
                        val isSelected = value == selected
                        ToggleButton(
                            checked = isSelected,
                            enabled = enabled,
                            onCheckedChange = {
                                if (!isSelected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelected(value)
                                }
                            },
                            shapes = when {
                                rowOptions.size == 1 -> ToggleButtonShapes(
                                    shape = ToggleButtonDefaults.shape,
                                    pressedShape = ToggleButtonDefaults.pressedShape,
                                    checkedShape = ToggleButtonDefaults.checkedShape
                                )
                                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                index == rowOptions.lastIndex ->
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
                            Text(text = label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
