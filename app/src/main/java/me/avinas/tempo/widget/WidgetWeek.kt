package me.avinas.tempo.widget

/** A weekly chart keeps each weekday's position, even with stale or malformed input. */
internal fun parseWidgetWeek(encoded: String?): List<Float> {
    if (encoded.isNullOrBlank()) return emptyList()
    val values = encoded.split(',', limit = 8)
    return List(7) { index ->
        values.getOrNull(index)?.toFloatOrNull()?.takeIf {
            it.isFinite() && it >= 0f
        } ?: 0f
    }
}
