@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TileColors
import me.avinas.tempo.ui.appearance.AppearanceDensity
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicy
import me.avinas.tempo.ui.theme.LocalTempoAppearance
import me.avinas.tempo.ui.theme.LocalTempoPalette

/**
 * Tempo's own music-first tonal tiles, not a copied visual asset from another app.
 *
 * A multi-accent surface is deliberately different from a monochrome Material
 * card, but all text remains onSurface for legibility in Light, Dark, OLED,
 * wallpaper-derived and user-created palettes.
 */
enum class TempoTileTone { AQUA, SKY, LILAC, ROSE, AMBER }

data class TempoTileSwatch(
    val container: Color,
    val iconContainer: Color,
    val foreground: Color,
    val shape: Shape
)

/** Text/icons must remain readable even after a custom palette changes a tile's base. */
internal fun tileForegroundFor(container: Color, iconContainer: Color, preferred: Color): Color {
    fun contrast(a: Color, b: Color): Float {
        val light = maxOf(a.luminance(), b.luminance())
        val dark = minOf(a.luminance(), b.luminance())
        return (light + 0.05f) / (dark + 0.05f)
    }
    fun weakest(color: Color) = minOf(
        contrast(color, container),
        contrast(color, iconContainer)
    )
    if (weakest(preferred) >= 4.5f) return preferred
    // Very light/dark custom surfaces may make the normal text role unsuitable.
    // Fall back to the stronger polarity rather than an arbitrary accent.
    return if (weakest(Color.Black) >= weakest(Color.White)) Color.Black else Color.White
}

@Composable
fun tempoTileSwatch(tone: TempoTileTone): TempoTileSwatch {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalTempoPalette.current.isDark
    val shape = when (tone) {
        TempoTileTone.AQUA -> MaterialShapes.Clover4Leaf.toShape()
        TempoTileTone.SKY -> MaterialShapes.Cookie6Sided.toShape()
        TempoTileTone.LILAC -> MaterialShapes.Flower.toShape()
        TempoTileTone.ROSE -> MaterialShapes.Cookie9Sided.toShape()
        TempoTileTone.AMBER -> MaterialShapes.Sunny.toShape()
    }
    return settingsTileSwatch(tone, scheme.surfaceContainerLow, scheme.onSurface, dark, shape)
}

internal fun settingsTileSwatch(
    tone: TempoTileTone,
    base: Color,
    foreground: Color,
    dark: Boolean,
    shape: Shape
): TempoTileSwatch {
    val seed = when (tone) {
        TempoTileTone.AQUA -> TileColors.Aqua
        TempoTileTone.SKY -> TileColors.Sky
        TempoTileTone.LILAC -> TileColors.Lilac
        TempoTileTone.ROSE -> TileColors.Rose
        TempoTileTone.AMBER -> TileColors.Amber
    }
    val container = lerp(base, seed, if (dark) 0.21f else 0.32f)
    val iconContainer = lerp(container, seed, if (dark) 0.24f else 0.36f)
    return TempoTileSwatch(
        container,
        iconContainer,
        tileForegroundFor(container, iconContainer, foreground),
        shape
    )
}

/** Shared, responsive metric tile used by Profile and listening analytics. */
@Composable
fun TempoMetricTile(
    value: String,
    label: String,
    icon: ImageVector,
    tone: TempoTileTone,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    minimumHeight: Dp = 144.dp,
    onClick: (() -> Unit)? = null
) {
    val swatch = tempoTileSwatch(tone)
    val dense = LocalTempoAppearance.current.density == AppearanceDensity.COMPACT
    val tileHeight = if (dense) (minimumHeight - 20.dp).coerceAtLeast(108.dp) else minimumHeight
    val surfaceModifier = modifier.heightIn(min = tileHeight)
    if (onClick == null) {
        Surface(
            modifier = surfaceModifier,
            shape = MaterialTheme.shapes.extraLarge,
            color = swatch.container,
            contentColor = swatch.foreground
        ) {
            TempoMetricTileBody(value, label, icon, supportingText, swatch, dense)
        }
    } else {
        // Keep click semantics and ripple on one Material Surface. Scale just
        // the tapped tile using its interaction source; no list-wide animation
        // or per-frame recomposition of the metric text is needed.
        val interactions = remember { MutableInteractionSource() }
        val pressed by interactions.collectIsPressedAsState()
        val allowMotion = !LocalAppearanceRuntimePolicy.current.reduceMotion
        val scale by animateFloatAsState(
            targetValue = if (allowMotion && pressed) 0.97f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "metricTilePressScale"
        )
        Surface(
            onClick = onClick,
            modifier = surfaceModifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            interactionSource = interactions,
            shape = MaterialTheme.shapes.extraLarge,
            color = swatch.container,
            contentColor = swatch.foreground
        ) {
            TempoMetricTileBody(value, label, icon, supportingText, swatch, dense)
        }
    }
}

@Composable
private fun TempoMetricTileBody(
    value: String,
    label: String,
    icon: ImageVector,
    supportingText: String?,
    swatch: TempoTileSwatch,
    dense: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(if (dense) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Polygon shapes belong on decorative symbols, not behind text.
        Surface(
            modifier = Modifier.size(if (dense) 40.dp else 48.dp),
            shape = swatch.shape,
            color = swatch.iconContainer,
            contentColor = swatch.foreground
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = swatch.foreground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = swatch.foreground,
            maxLines = 2
        )
        if (!supportingText.isNullOrBlank()) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.labelSmall,
                color = swatch.foreground,
                maxLines = 3
            )
        }
    }
}
