package me.avinas.tempo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StatsCacheKeyPartsTest {
    @Test
    fun artistBatchDoesNotAliasJavaHashCollisions() {
        assertEquals(listOf("Aa").hashCode(), listOf("BB").hashCode())
        assertNotEquals(StatsCacheKeyParts.names(listOf("Aa")), StatsCacheKeyParts.names(listOf("BB")))
        assertNotEquals(StatsCacheKeyParts.names(listOf("a", "bc")), StatsCacheKeyParts.names(listOf("ab", "c")))
    }

    @Test
    fun literalAllIsNotAnUnfilteredHistoryRequest() {
        assertNotEquals(StatsCacheKeyParts.text(null), StatsCacheKeyParts.text("all"))
        assertNotEquals(StatsCacheKeyParts.text(null), StatsCacheKeyParts.text(""))
    }

    @Test
    fun calendarScopedEventOnlyKeysRemainMetadataIndependent() {
        assertFalse(StatsCacheDependencies.affectedByMetadata("streak|calendar:2026-12-05:Asia/Kolkata", false))
    }
}
