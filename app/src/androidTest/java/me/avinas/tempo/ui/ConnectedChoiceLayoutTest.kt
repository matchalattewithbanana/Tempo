package me.avinas.tempo.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.avinas.tempo.designsystem.TempoChoiceLabels
import me.avinas.tempo.designsystem.TempoConnectedChoiceGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ConnectedChoiceLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val labels = listOf("This month", "This year", "All time")

    @Test
    fun choiceLabelsOwnAnImmutableSnapshot() {
        val mutable = mutableListOf("Week", "Month")
        val options = TempoChoiceLabels(mutable)
        mutable[0] = "Changed"
        assertEquals("Week", options[0])
        assertEquals(TempoChoiceLabels(listOf("Week", "Month")), options)
    }

    @Test
    fun narrowGroupStacksChoicesAtDefaultTextSize() {
        assertStackedChoices(width = 220.dp, fontScale = 1f)
    }

    @Test
    fun groupStacksChoicesAtDoubleTextSize() {
        assertStackedChoices(width = 320.dp, fontScale = 2f)
    }

    private fun assertStackedChoices(width: Dp, fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TempoConnectedChoiceGroup(
                    options = TempoChoiceLabels(labels),
                    selectedIndex = 0,
                    onSelectedIndex = {},
                    modifier = Modifier.width(width)
                )
            }
        }

        val radioButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val choices = labels.map { label ->
            compose.onNodeWithText(label).assert(radioButton).fetchSemanticsNode().boundsInRoot
        }
        val minHeight = with(compose.density) { 48.dp.roundToPx() }
        assertTrue(choices.all { it.height >= minHeight })
        assertTrue(choices.zipWithNext().all { (first, next) -> first.bottom <= next.top })
    }
}
