package me.avinas.tempo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StatsCacheKeyPartsTest {
    @Test
    fun artistBatchDoesNotAliasJavaHashCollisions() {
        assertEquals(listOf("Aa").hashCode(), listOf("BB").hashCode())
        assertNotEquals(
            StatsCacheKeyParts.names(listOf("Aa")),
            StatsCacheKeyParts.names(listOf("BB"))
        )
        assertNotEquals(
            StatsCacheKeyParts.names(listOf("a", "bc")),
            StatsCacheKeyParts.names(listOf("ab", "c"))
        )
    }

    @Test
    fun literalAllIsNotAnUnfilteredHistoryRequest() {
        assertNotEquals(StatsCacheKeyParts.text(null), StatsCacheKeyParts.text("all"))
        assertNotEquals(StatsCacheKeyParts.text(null), StatsCacheKeyParts.text(""))
    }

    @Test
    fun rankingSearchKeepsDistinctUnicodeQueriesSeparate() {
        assertNotEquals(
            StatsCacheKeyParts.rankingSearch("Écho"),
            StatsCacheKeyParts.rankingSearch("écho")
        )
        assertNotEquals(
            StatsCacheKeyParts.rankingSearch("İ"),
            StatsCacheKeyParts.rankingSearch("i\u0307")
        )
        assertNotEquals(
            StatsCacheKeyParts.rankingSearch("%"),
            StatsCacheKeyParts.rankingSearch("_")
        )
        assertEquals(
            StatsCacheKeyParts.rankingSearch("Écho"),
            StatsCacheKeyParts.rankingSearch("Écho")
        )
    }

    @Test
    fun calendarScopedEventOnlyKeysRemainMetadataIndependent() {
        assertFalse(
            StatsCacheDependencies.affectedByMetadata(
                "streak|calendar:2026-12-05:Asia/Kolkata",
                false
            )
        )
    }
}
