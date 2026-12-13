package me.avinas.tempo.designsystem

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object TempoSpacing {
    val tiny = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val section = 24.dp
    val touchTarget = 48.dp
}

object TempoElevation {
    val flat = 0.dp
    val raised = 2.dp
}

object TempoIcons {
    val externalLink: ImageVector get() = Icons.Outlined.OpenInNew
}

object TempoTypography {
    val labelTiny: TextStyle
        @Composable get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
}

@Immutable
data class TempoSemanticColors(
    val success: Color,
    val warning: Color,
    val info: Color,
    val hero: Color,
    val onHero: Color,
    val scrim: Color
)

val tempoSemanticColors: TempoSemanticColors
    @Composable get() {
        val scheme = MaterialTheme.colorScheme
        val dark = scheme.surface.luminance() < 0.179f
        return TempoSemanticColors(
            success = if (dark) Color(0xFF8BDD9D) else Color(0xFF176432),
            warning = if (dark) Color(0xFFFFD479) else Color(0xFF735400),
            info = if (dark) Color(0xFFABC7FF) else Color(0xFF174D8C),
            hero = scheme.primaryContainer,
            onHero = scheme.onPrimaryContainer,
            scrim = scheme.scrim.copy(alpha = 0.52f)
        )
    }

object TempoMotion {
    fun scheme(reduceMotion: Boolean): MotionScheme =
        if (reduceMotion) InstantMotionScheme else MotionScheme.expressive()

    @Composable
    fun <T> spatial(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

    @Composable
    fun <T> effects(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()
}

private object InstantMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}
