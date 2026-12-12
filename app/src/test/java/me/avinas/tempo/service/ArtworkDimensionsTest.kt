package me.avinas.tempo.service

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkDimensionsTest {
    @Test
    fun artworkFitsWithoutUpscalingOrZeroDimensions() {
        val cases = listOf(
            Triple(512, 512, 512) to (512 to 512),
            Triple(128, 256, 512) to (128 to 256),
            Triple(1024, 768, 512) to (512 to 384),
            Triple(768, 1024, 512) to (384 to 512),
            Triple(1, 8192, 512) to (1 to 512),
            Triple(8192, 1, 512) to (512 to 1),
            Triple(Int.MAX_VALUE, 1, 512) to (512 to 1),
            Triple(Int.MAX_VALUE, Int.MAX_VALUE, 512) to (512 to 512),
        )
        for ((input, expected) in cases) {
            assertEquals(expected, boundedArtworkDimensions(input.first, input.second, input.third))
        }
    }

    @Test
    fun largeDimensionsRemainBoundedWithoutIntegerOverflow() {
        val random = Random(42)
        repeat(10_000) {
            val w = random.nextInt(1, Int.MAX_VALUE)
            val h = random.nextInt(1, Int.MAX_VALUE)
            val cap = random.nextInt(1, 8193)
            val (x, y) = boundedArtworkDimensions(w, h, cap)
            assertTrue(x in 1..minOf(w, cap) && y in 1..minOf(h, cap))
            assertEquals(minOf(maxOf(w, h), cap), maxOf(x, y))
        }
    }
}
