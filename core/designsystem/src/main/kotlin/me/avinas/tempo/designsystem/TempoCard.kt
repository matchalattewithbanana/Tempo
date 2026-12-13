package me.avinas.tempo.designsystem

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class TempoCardVariant { FLAT, TONAL, ELEVATED, HERO }

@Composable
fun TempoCard(
    modifier: Modifier = Modifier,
    variant: TempoCardVariant = TempoCardVariant.TONAL,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isHero = variant == TempoCardVariant.HERO
    val shapes = MaterialTheme.shapes
    val shape = if (isHero) shapes.extraExtraLarge else shapes.extraLarge
    val elevation =
        if (variant == TempoCardVariant.ELEVATED) TempoElevation.raised else TempoElevation.flat
    val background =
        when (variant) {
            TempoCardVariant.FLAT -> scheme.surface
            TempoCardVariant.TONAL -> scheme.surfaceContainerLow
            TempoCardVariant.ELEVATED -> scheme.surfaceContainerHigh
            TempoCardVariant.HERO -> tempoSemanticColors.hero
        }
    Surface(
        modifier = modifier,
        shape = shape,
        color = background,
        contentColor = if (isHero) tempoSemanticColors.onHero else scheme.onSurface,
        shadowElevation = elevation,
        content = content
    )
}

@Composable
fun TempoBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(
                horizontal = TempoSpacing.medium,
                vertical = TempoSpacing.tiny
            ),
            style = MaterialTheme.typography.labelMedium
        )
    }
}
