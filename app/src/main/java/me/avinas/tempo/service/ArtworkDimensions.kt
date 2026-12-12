package me.avinas.tempo.service

/** Fit within the artwork cache limit without upscaling or producing a zero dimension. */
internal fun boundedArtworkDimensions(width: Int, height: Int, maxDimension: Int): Pair<Int, Int> {
    require(width > 0 && height > 0 && maxDimension > 0)
    val largest = maxOf(width, height)
    if (largest <= maxDimension) return width to height
    return (width.toLong() * maxDimension / largest).toInt().coerceAtLeast(1) to
        (height.toLong() * maxDimension / largest).toInt().coerceAtLeast(1)
}
