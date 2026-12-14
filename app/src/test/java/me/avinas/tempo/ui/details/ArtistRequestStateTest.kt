package me.avinas.tempo.ui.details

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistRequestStateTest {
    @Test
    fun replacementDoesNotDisplayPreviousArtistActionsOrPercentile() {
        val next = ArtistDetailsUiState(
            isLoading = false,
            artistPercentile = 0.9,
            error = "Previous artist",
            isRefreshingImage = true,
            showRenameDialog = true,
            showSplitDialog = true,
            manualMetadataError = true
        ).beginArtistRequest()
        assertTrue(next.isLoading)
        assertNull(next.artistDetails)
        assertNull(next.artistPercentile)
        assertNull(next.error)
        assertFalse(next.isRefreshingImage)
        assertFalse(next.showRenameDialog)
        assertFalse(next.showSplitDialog)
        assertFalse(next.manualMetadataError)
    }
}
