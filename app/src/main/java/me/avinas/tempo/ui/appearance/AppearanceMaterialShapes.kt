package me.avinas.tempo.ui.appearance

import androidx.compose.material3.Shapes
import me.avinas.tempo.designsystem.TempoCornerStyle
import me.avinas.tempo.designsystem.TempoShapes

object AppearanceMaterialShapes {
    fun resolve(choice: AppearanceShape): Shapes = TempoShapes.resolve(
        when (choice) {
            AppearanceShape.SOFT -> TempoCornerStyle.SOFT
            AppearanceShape.MODERATE -> TempoCornerStyle.MODERATE
            AppearanceShape.SHARP -> TempoCornerStyle.SHARP
        }
    )
}
