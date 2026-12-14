package me.avinas.tempo.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Fixed export artwork tokens, independent of the device appearance. */
object TempoSharePodium {
    val silverLight = Color(0xFFE2E8F0)
    val silverShade = Color(0xFF94A3B8)
    val bronzeLight = Color(0xFFCD7F32)
    val bronzeShade = Color(0xFFB45309)
    val accentBarShape = RoundedCornerShape(2.dp)
    val artworkShape = RoundedCornerShape(8.dp)
    val stepShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
}
