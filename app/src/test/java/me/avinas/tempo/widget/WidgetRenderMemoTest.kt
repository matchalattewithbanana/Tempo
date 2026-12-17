package me.avinas.tempo.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRenderMemoTest {
    private val snapshot = WidgetRenderFingerprint(
        type = "ARTIST",
        values = mapOf("artist" to "A", "duration" to "1h"),
        artwork = listOf("image:revision1"),
        configuration = "light/en",
        sizes = "100,100",
        day = "2026-12-05",
    )

    @Test
    fun onlyExactSuccessfulSnapshotCanBeSkipped() {
        val memo = WidgetRenderMemo()
        assertFalse(memo.matches(1, snapshot))
        memo.record(1, snapshot)
        assertTrue(memo.matches(1, snapshot))
        assertFalse(memo.matches(2, snapshot))
        assertFalse(memo.matches(1, snapshot.copy(values = mapOf("duration" to "2h"))))
        assertFalse(memo.matches(1, snapshot.copy(artwork = listOf("image:revision2"))))
        assertFalse(memo.matches(1, snapshot.copy(configuration = "dark/en")))
        assertFalse(memo.matches(1, snapshot.copy(sizes = "200,100")))
        assertFalse(memo.matches(1, snapshot.copy(day = "2026-12-06")))
    }

    @Test
    fun renderOnlyChangesCanReusePreviouslyAppliedValues() {
        val memo = WidgetRenderMemo()
        assertFalse(memo.matchesValues(1, snapshot))
        memo.record(1, snapshot)
        val changes = listOf(
            snapshot.copy(artwork = listOf("image:revision2")),
            snapshot.copy(configuration = "dark/en"),
            snapshot.copy(sizes = "200,100"),
            snapshot.copy(day = "2026-12-06"),
        )
        for (change in changes) {
            assertFalse(memo.matches(1, change))
            assertTrue(memo.matchesValues(1, change))
        }
        assertFalse(memo.matchesValues(2, snapshot))
        assertFalse(memo.matchesValues(1, snapshot.copy(type = "WEEKLY")))
        assertFalse(memo.matchesValues(1, snapshot.copy(values = mapOf("artist" to null))))
        memo.forget(1)
        assertFalse(memo.matchesValues(1, snapshot))
    }

    @Test
    fun failedOrRemovedWidgetRequiresNextRender() {
        val memo = WidgetRenderMemo()
        memo.record(1, snapshot)
        memo.record(2, snapshot)
        memo.forget(1)
        memo.retain(setOf(1))
        assertFalse(memo.matches(1, snapshot))
        assertFalse(memo.matches(2, snapshot))
    }
}
