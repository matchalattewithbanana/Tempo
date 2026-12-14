package me.avinas.tempo.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetWeekTest {
    @Test
    fun missingStateDoesNotDrawAChart() {
        assertEquals(emptyList<Float>(), parseWidgetWeek(null))
        assertEquals(emptyList<Float>(), parseWidgetWeek(""))
    }

    @Test
    fun malformedDaysStayInTheirOriginalPositions() {
        assertEquals(
            listOf(1f, 0f, 3f, 0f, 0f, 0f, 7f),
            parseWidgetWeek("1,bad,3,NaN,Infinity,-2,7,999")
        )
    }

    @Test
    fun partialWeeksArePaddedWithoutMovingDays() {
        assertEquals(listOf(10f, 0f, 30f, 0f, 0f, 0f, 0f), parseWidgetWeek("10,,30"))
    }
}
