package me.avinas.tempo.ui

import android.graphics.Bitmap
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.awaitCancellation
import me.avinas.tempo.R
import me.avinas.tempo.ui.stats.PosterAlbum
import me.avinas.tempo.ui.stats.PosterAlbumPicker
import me.avinas.tempo.ui.stats.rememberPosterArtwork
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AlbumPosterEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun changingQueryCancelsCatalogRequestAndLetsTheNewQueryRun() {
        val requests = ConcurrentLinkedQueue<String>()
        val firstCancelled = AtomicBoolean(false)
        val catalogButton = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.album_poster_catalog)
        compose.setContent {
            PosterAlbumPicker(
                searchLibrary = { emptyList() },
                searchCatalog = { query, _ ->
                    requests.add(query)
                    if (query == "First") {
                        try {
                            awaitCancellation()
                        } finally {
                            firstCancelled.set(true)
                        }
                    }
                    listOf(PosterAlbum("Current catalog result", "Artist", null))
                },
                unavailable = emptySet(),
                onPick = {},
                onDismiss = {}
            )
        }

        val searchField = compose.onNode(hasSetTextAction())
        searchField.performTextReplacement("First")
        compose.onNodeWithText(catalogButton).performClick()
        compose.waitUntil { requests.contains("First") }

        searchField.performTextReplacement("Second")
        compose.waitUntil { firstCancelled.get() }
        assertEquals(listOf("First"), requests.toList())
        compose.onNodeWithText(catalogButton).performClick()
        awaitText("Current catalog result")
        assertEquals(listOf("First", "Second"), requests.toList())
    }

    @Test fun replacingPosterArtClearsTheOldPreviewAndCancelsSupersededLoads() {
        val first = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
        val last = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888)
        val albums = mutableStateOf(listOf(PosterAlbum("First", "Artist", "first")))
        val middleStarted = AtomicBoolean(false)
        val middleCancelled = AtomicBoolean(false)
        compose.setContent {
            val art = rememberPosterArtwork(albums.value) { url ->
                when (url) {
                    "first" -> first
                    "middle" -> {
                        middleStarted.set(true)
                        try {
                            awaitCancellation()
                        } finally {
                            middleCancelled.set(true)
                        }
                    }
                    else -> last
                }
            }
            Text(art?.single()?.let { "Ready for export: ${it.width}" } ?: "Artwork loading")
        }

        awaitText("Ready for export: 2")
        compose.runOnIdle { albums.value = listOf(PosterAlbum("Middle", "Artist", "middle")) }
        compose.waitUntil { middleStarted.get() }
        compose.onNodeWithText("Artwork loading").assertIsDisplayed()
        compose.onNodeWithText("Ready for export: 2").assertDoesNotExist()

        compose.runOnIdle { albums.value = listOf(PosterAlbum("Last", "Artist", "last")) }
        compose.waitUntil { middleCancelled.get() }
        awaitText("Ready for export: 3")
    }

    private fun awaitText(text: String) {
        compose.waitUntil(5_000L) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
