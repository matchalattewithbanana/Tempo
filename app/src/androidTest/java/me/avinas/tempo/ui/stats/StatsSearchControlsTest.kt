package me.avinas.tempo.ui.stats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import me.avinas.tempo.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StatsSearchControlsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun clearAndCloseAreSeparateActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var lastQuery = "album"
        var closeCount = 0
        compose.setContent {
            var query by remember { mutableStateOf(lastQuery) }
            StatsSearchField(
                query = query,
                onQueryChange = {
                    query = it
                    lastQuery = it
                },
                fieldLabel = context.getString(R.string.stats_search_open),
                onClose = { closeCount++ }
            )
        }
        compose.onNodeWithContentDescription(
            context.getString(R.string.stats_search_clear)
        ).performClick()
        compose.runOnIdle {
            assertEquals("", lastQuery)
            assertEquals(0, closeCount)
        }
        compose.onNodeWithContentDescription(
            context.getString(R.string.stats_search_close)
        ).performClick()
        compose.runOnIdle { assertEquals(1, closeCount) }
    }
}
