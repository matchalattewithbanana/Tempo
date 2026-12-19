package me.avinas.tempo.ui.util

import me.avinas.tempo.R
import me.avinas.tempo.data.stats.InsightType
import org.junit.Assert.assertEquals
import org.junit.Test

class UiEnumLabelsTest {
    @Test fun everyInsightHasItsOwnResource() {
        assertEquals(
            InsightType.entries.size,
            InsightType.entries.map(::insightTypeLabel).toSet().size
        )
        assertEquals(
            R.string.insight_label_danceability,
            insightTypeLabel(InsightType.DANCEABILITY)
        )
        assertEquals(R.string.insight_label_peak_time, insightTypeLabel(InsightType.PEAK_TIME))
    }

    @Test fun tierIdentifiersMapToStableLabelsAndUnknownsHaveFallback() {
        assertEquals(R.string.lastfm_tier_quick, lastFmTierLabel("QUICK"))
        assertEquals(R.string.lastfm_tier_standard, lastFmTierLabel("STANDARD"))
        assertEquals(R.string.lastfm_tier_deep, lastFmTierLabel("DEEP"))
        assertEquals(R.string.lastfm_tier_other, lastFmTierLabel("FUTURE"))
    }
}
