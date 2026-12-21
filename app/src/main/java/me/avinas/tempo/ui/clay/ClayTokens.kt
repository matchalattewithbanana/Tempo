package me.avinas.tempo.ui.clay

import androidx.compose.ui.graphics.Color
import me.avinas.tempo.designsystem.ClayColors

/**
 * Candy palette sampled from welcome.png (marigold / hibiscus / leaf).
 * One token per meaning; add here instead of a raw hex at call sites.
 */
object ClayTokens {
    val Marigold = ClayColors.Marigold // music / joy
    val Sky = ClayColors.Sky // info / calm
    val Mint = ClayColors.Mint // safe / local
    val Lavender = ClayColors.Lavender // playful
    val Lemon = ClayColors.Lemon // energy
    val Peach = ClayColors.Peach // warm muted
    val Pink = ClayColors.Pink // builder

    /** Detail tone for insets on clay, per clay.css light content. */
    val Cream = ClayColors.Cream
}

/** Linear blend between two colors. The workhorse behind rims and edges. */
fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f
)

/** Attached slab-side tone: the base pulled toward black, hue kept. */
fun clayEdge(base: Color): Color = mix(base, Color.Black, 0.45f)
