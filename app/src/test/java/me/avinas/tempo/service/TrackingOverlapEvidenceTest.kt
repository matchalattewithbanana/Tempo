package me.avinas.tempo.service

import me.avinas.tempo.service.TrackingOverlapEvidence.ActivePlayer
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingOverlapEvidenceTest {
    @Test
    fun `overlap changes emit the active count without per-player data`() {
        val counts = mutableListOf<Int>()
        val evidence = TrackingOverlapEvidence { counts.add(it) }
        val first = ActivePlayer("first", 1_000)
        val second = ActivePlayer("second", 2_000)

        evidence.sample(listOf(first))
        evidence.sample(listOf(first, second))
        evidence.sample(listOf(second, first))
        evidence.sample(listOf(second, first.copy(resumedElapsedMs = 3_000)))
        evidence.sample(listOf(second))

        assertEquals(listOf(2, 2, 1), counts)
    }

    @Test
    fun `equal resume times keep the current candidate`() {
        val counts = mutableListOf<Int>()
        val evidence = TrackingOverlapEvidence { counts.add(it) }
        val incumbent = ActivePlayer("a", 1_000)
        val challenger = ActivePlayer("z", 1_000)

        evidence.sample(listOf(incumbent))
        evidence.sample(listOf(challenger, incumbent))
        evidence.sample(listOf(incumbent, challenger))
        evidence.sample(listOf(challenger))

        assertEquals(listOf(2, 1), counts)
    }
}
