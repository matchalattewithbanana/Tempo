package me.avinas.tempo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodAggregationTest {
    private val real = MoodSample(0.25, 0.75, 0.5, 0.125, 120.0, true)
    private val estimated = MoodSample(0.75, 0.25, 0.5, 0.375)

    @Test
    fun repeatedPlaysReuseDecodeButStillContributeIndividually() {
        var decodes = 0
        val memo = MoodSampleMemo(decode = {
            decodes++
            real
        })
        val payload = MoodPayload("json", null, null)
        val accumulator = MoodAccumulator()
        repeat(10_000) { accumulator.add(memo.sample(payload)) }
        val result = requireNotNull(accumulator.result())
        assertEquals(1, decodes)
        assertEquals(10_000, result.sample_size)
        assertEquals(10_000, result.real_sample_size)
        assertEquals(120f, requireNotNull(result.avg_tempo), 0f)
        assertEquals(0.25f, requireNotNull(result.avg_valence), 0f)
    }

    @Test
    fun sampleMemoIncludesAllMetadataAndRetainsNullResultsWithinItsBound() {
        var decodes = 0
        val memo = MoodSampleMemo(decode = {
            decodes++
            null
        }, capacity = 2)
        val a = MoodPayload(null, "sad", "rock")
        val b = a.copy(genres = "pop")
        val c = a.copy(tags = "happy")
        assertNull(memo.sample(a))
        assertNull(memo.sample(b))
        assertNull(memo.sample(a))
        assertNull(memo.sample(c))
        assertNull(memo.sample(b))
        assertEquals(4, decodes)
    }

    @Test
    fun oversizedPayloadAndFailedDecodesAreNotRetained() {
        var decodes = 0
        val failure = IllegalStateException("temporary failure")
        val memo = MoodSampleMemo(decode = {
            decodes++
            if (it.tags == "fail") throw failure
            real
        })
        val huge = MoodPayload("x".repeat(8193), null, null)
        repeat(2) { assertSame(real, memo.sample(huge)) }
        repeat(2) {
            assertSame(
                failure,
                runCatching {
                    memo.sample(MoodPayload(null, "fail", null))
                }.exceptionOrNull()
            )
        }
        assertEquals(4, decodes)
    }

    @Test
    fun mixedSamplesKeepSeparateRealAndEstimatedCountsAndVerifiedTempo() {
        val accumulator = MoodAccumulator()
        assertNull(accumulator.result())
        accumulator.add(real)
        accumulator.add(real)
        accumulator.add(estimated)
        accumulator.add(null)
        val result = requireNotNull(accumulator.result())
        assertEquals(3, result.sample_size)
        assertEquals(2, result.real_sample_size)
        assertEquals(1, result.estimated_sample_size)
        assertEquals((1.25 / 3).toFloat(), requireNotNull(result.avg_valence), 0f)
        assertEquals(120f, requireNotNull(result.avg_tempo), 0f)
        assertTrue(requireNotNull(result.avg_energy) > requireNotNull(result.avg_valence))

        val estimatesOnly = MoodAccumulator().apply { add(estimated) }
        assertNull(requireNotNull(estimatesOnly.result()).avg_tempo)
    }
}
