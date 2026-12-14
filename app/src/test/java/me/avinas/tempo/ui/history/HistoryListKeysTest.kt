package me.avinas.tempo.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HistoryListKeysTest {
    @Test
    fun namespacesDoNotCollideForMatchingIdsAndLabels() {
        val keys = listOf(
            HistoryListKeys.event(42),
            HistoryListKeys.event(42, importedSection = true),
            HistoryListKeys.archive(42),
            HistoryListKeys.header("42"),
            HistoryListKeys.header("42", importedSection = true)
        )
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun eventAndArchiveKeysAreStableAndIdentityBased() {
        assertEquals(HistoryListKeys.event(42), HistoryListKeys.event(42))
        assertNotEquals(HistoryListKeys.event(42), HistoryListKeys.event(43))
        assertEquals("archive:track:42", HistoryListKeys.archive(42))
    }
}
