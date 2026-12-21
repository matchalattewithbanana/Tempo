package me.avinas.tempo.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class UiStateTest {
    @Test
    fun firstLoadAndRetryTakePrecedenceOverStaleErrors() {
        for (failed in listOf(true, false)) {
            assertSame(UiState.Loading, resolveUiState<Unit>(null, true, failed, LoadIssue.HOME))
        }
        assertSame(UiState.Empty, resolveUiState<Unit>(null, false, false, LoadIssue.HOME))
        assertEquals(
            UiState.Error(LoadIssue.HISTORY),
            resolveUiState<Unit>(null, false, true, LoadIssue.HISTORY)
        )
    }

    @Test
    fun refreshKeepsLoadedRowsAndExposesFailuresWithoutDroppingData() {
        val rows = listOf(1, 2)
        for (failed in listOf(true, false)) {
            assertEquals(
                UiState.Content(rows),
                resolveUiState(rows, true, failed, LoadIssue.HISTORY)
            )
        }
        assertEquals(
            UiState.Partial(rows, LoadIssue.REFRESH),
            resolveUiState(rows, false, true, LoadIssue.HISTORY)
        )
        assertEquals(UiState.Content(rows), resolveUiState(rows, false, false, LoadIssue.HISTORY))
    }
}
