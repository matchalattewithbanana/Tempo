package me.avinas.tempo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import java.text.NumberFormat
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.ui.util.observableLocale

/** Roll the visible count while exposing a single, current value to accessibility services. */
@Composable
fun NumberRoll(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleSmall,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    val locale = observableLocale()
    val formatter = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val valueText = formatter.format(value)
    val semantics = modifier.clearAndSetSemantics { contentDescription = valueText }
    if (rememberReducedMotion()) {
        Text(valueText, modifier = semantics, style = style, color = color)
        return
    }

    val slide = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    AnimatedContent(
        targetState = value,
        modifier = semantics,
        transitionSpec = {
            val sign = if (targetState > initialState) 1 else -1
            slideInVertically(slide) { it * sign } togetherWith
                slideOutVertically(slide) { -it * sign }
        },
        label = "NumberRoll"
    ) { count ->
        Text(formatter.format(count), style = style, color = color)
    }
}
