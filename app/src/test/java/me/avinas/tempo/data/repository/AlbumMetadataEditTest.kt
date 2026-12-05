package me.avinas.tempo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumMetadataEditTest {
    @Test
    fun titleOnlyEditKeepsYearAndTypeFetchedAfterOpeningTheEditor() {
        val original = AlbumMetadataFields("Original", null, null)
        val current = AlbumMetadataFields("Original", 2002, "Album")
        val draft = original.copy(title = "Renamed")

        assertEquals(current.copy(title = "Renamed"), mergeEditedAlbumMetadata(current, original, draft))
    }

    @Test
    fun intentionalClearsAndEditsApplyOnlyToChangedFields() {
        val original = AlbumMetadataFields("Original", 1999, "Album")
        val current = AlbumMetadataFields("Current title", 2002, "Album")
        val draft = original.copy(year = null, type = " EP ")

        assertEquals(
            AlbumMetadataFields("Current title", null, "EP"),
            mergeEditedAlbumMetadata(current, original, draft),
        )
    }
}
