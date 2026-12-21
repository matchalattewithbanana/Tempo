package me.avinas.tempo.ui.spotlight

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.avinas.tempo.ui.components.GlassCard

/** Canvas and picker previews omit the share action. */
@Composable
internal fun InsightCard(
    data: SpotlightCardData,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null
) {
    val showShare = onShare != null
    val share = onShare ?: {}
    when (data) {
        is SpotlightCardData.CosmicClock ->
            CosmicClockInsight(data, showShare, modifier, share)
        is SpotlightCardData.WeekendWarrior ->
            WeekendWarriorInsight(data, showShare, modifier, share)
        is SpotlightCardData.ForgottenFavorite ->
            ForgottenFavoriteInsight(data, showShare, modifier, share)
        is SpotlightCardData.DeepDive ->
            DeepDiveInsight(data, showShare, modifier, share)
        is SpotlightCardData.ArtistLoyalty ->
            ArtistLoyaltyInsight(data, showShare, modifier, share)
        is SpotlightCardData.Discovery ->
            DiscoveryInsight(data, showShare, modifier, share)
        is SpotlightCardData.NewObsession ->
            NewObsessionInsight(data, showShare, modifier, share)
        is SpotlightCardData.ListeningPeak ->
            ListeningPeakInsight(data, showShare, modifier, share)
        is SpotlightCardData.EarlyAdopter ->
            EarlyAdopterInsight(data, showShare, modifier, share)
    }
}

internal enum class InsightStyle { PADDED, FULL_BLEED, PAPER }

@Composable
internal fun InsightSurface(
    modifier: Modifier,
    style: InsightStyle,
    backgroundColor: Color,
    content: @Composable () -> Unit
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = if (style == InsightStyle.FULL_BLEED) {
            MaterialTheme.shapes.extraLarge
        } else {
            MaterialTheme.shapes.extraLargeIncreased
        },
        backgroundColor = backgroundColor,
        contentPadding = PaddingValues(if (style == InsightStyle.PADDED) 24.dp else 0.dp),
        content = content
    )
}
