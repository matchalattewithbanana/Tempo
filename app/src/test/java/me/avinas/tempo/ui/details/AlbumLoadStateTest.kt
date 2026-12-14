package me.avinas.tempo.ui.details

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumLoadStateTest {
    @Test
    fun retryWithoutContentClearsFailureAndKeepsEditorState() {
        val state = AlbumDetailsUiState(
            isLoading = false,
            error = 1,
            isEditMode = true,
            addDialogVisible = true
        ).beginAlbumLoad()
        assertTrue(state.isLoading)
        assertFalse(state.isRefreshing)
        assertNull(state.error)
        assertTrue(state.isEditMode)
        assertTrue(state.addDialogVisible)
    }
}
