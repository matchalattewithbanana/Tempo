package me.avinas.tempo.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import me.avinas.tempo.designsystem.TempoCircularProgress
import me.avinas.tempo.designsystem.TempoLinearProgress
import me.avinas.tempo.designsystem.TempoProgressDefaults
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicy

@Composable
fun TempoCircularLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = TempoProgressDefaults.circularStrokeWidth,
) {
    TempoCircularProgress(
        reduceMotion = LocalAppearanceRuntimePolicy.current.reduceMotion,
        modifier = modifier,
        color = color,
        strokeWidth = strokeWidth,
    )
}

@Composable
fun TempoLinearLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    progress: (() -> Float)? = null,
) {
    TempoLinearProgress(
        reduceMotion = LocalAppearanceRuntimePolicy.current.reduceMotion,
        modifier = modifier,
        color = color,
        progress = progress,
    )
}
