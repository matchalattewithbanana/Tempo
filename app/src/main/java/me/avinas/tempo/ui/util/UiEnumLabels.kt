package me.avinas.tempo.ui.util

import me.avinas.tempo.R
import me.avinas.tempo.data.stats.InsightType

internal fun insightTypeLabel(type: InsightType): Int = when (type) {
    InsightType.MOOD -> R.string.insight_label_mood
    InsightType.DISCOVERY -> R.string.insight_label_discovery
    InsightType.BINGE -> R.string.insight_label_binge
    InsightType.GENRE -> R.string.insight_label_genre
    InsightType.PEAK_TIME -> R.string.insight_label_peak_time
    InsightType.LOYALTY -> R.string.insight_label_loyalty
    InsightType.ENERGY -> R.string.insight_label_energy
    InsightType.DANCEABILITY -> R.string.insight_label_danceability
    InsightType.TEMPO -> R.string.insight_label_tempo
    InsightType.ACOUSTICNESS -> R.string.insight_label_acousticness
    InsightType.STREAK -> R.string.insight_label_streak
    InsightType.ENGAGEMENT -> R.string.insight_label_engagement
    InsightType.RATE_APP -> R.string.insight_label_rate_app
}

internal fun lastFmTierLabel(name: String): Int = when (name) {
    "QUICK" -> R.string.lastfm_tier_quick
    "STANDARD" -> R.string.lastfm_tier_standard
    "DEEP" -> R.string.lastfm_tier_deep
    else -> R.string.lastfm_tier_other
}
