package me.avinas.tempo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SharedActionTargetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun everyActionPriorityHasMinimumTouchDimensions() {
        compose.setContent {
            Column {
                TempoActionPriority.entries.forEach { priority ->
                    TempoActionButton(
                        label = priority.name,
                        onClick = {},
                        priority = priority
                    )
                }
            }
        }
        val minimum = with(compose.density) { 48.dp.roundToPx() }
        TempoActionPriority.entries.forEach { priority ->
            val bounds = compose.onNodeWithText(priority.name).fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.width >= minimum)
            assertTrue(bounds.height >= minimum)
        }
    }
}
