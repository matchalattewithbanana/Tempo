package me.avinas.tempo.designsystem

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object TempoProgressDefaults {
    val circularStrokeWidth = 4.dp
}

@Composable
fun TempoCircularProgress(
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = TempoProgressDefaults.circularStrokeWidth
) {
    if (reduceMotion) {
        CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = strokeWidth)
    } else {
        CircularWavyProgressIndicator(modifier = modifier, color = color)
    }
}

@Composable
fun TempoLinearProgress(
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    progress: (() -> Float)? = null
) {
    if (progress == null) {
        if (reduceMotion) {
            LinearProgressIndicator(modifier = modifier, color = color)
        } else {
            LinearWavyProgressIndicator(modifier = modifier, color = color)
        }
    } else {
        val clampedProgress = { progress().coerceIn(0f, 1f) }
        if (reduceMotion) {
            LinearProgressIndicator(progress = clampedProgress, modifier = modifier, color = color)
        } else {
            LinearWavyProgressIndicator(
                progress = clampedProgress,
                modifier = modifier,
                color = color
            )
        }
    }
}
