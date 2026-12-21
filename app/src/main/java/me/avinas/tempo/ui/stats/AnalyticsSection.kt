package me.avinas.tempo.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.avinas.tempo.R
import me.avinas.tempo.data.stats.HourlyDistribution
import me.avinas.tempo.data.stats.InsightCardData
import me.avinas.tempo.data.stats.InsightType
import me.avinas.tempo.data.stats.ListeningOverview
import me.avinas.tempo.ui.components.StatCard
import me.avinas.tempo.ui.details.formatListeningTime
import me.avinas.tempo.ui.home.components.InsightCard
import me.avinas.tempo.ui.theme.LocalTempoPalette

@Composable
fun AnalyticsContent(analyticsData: AnalyticsUiData?, modifier: Modifier = Modifier) {
    if (analyticsData == null) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Overview Section
        OverviewSection(analyticsData.overview)

        // 2. Hourly Distribution Chart
        if (analyticsData.hourlyDistribution.isNotEmpty()) {
            HourlyChart(analyticsData.hourlyDistribution)
        }

        // 3. Insight Cards
        analyticsData.insightCards.forEach { insight ->
            InsightItem(insight)
        }
    }
}

@Composable
fun OverviewSection(overview: ListeningOverview) {
    val palette = LocalTempoPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Total Time Card
        StatCard(
            modifier = Modifier.weight(1f),
            gradientColors = listOf(palette.elevatedSurface, palette.surface)
        ) {
            Column {
                Text(
                    text = stringResource(R.string.details_total_time),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.mutedText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatListeningTime(overview.totalListeningTimeMs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.onSurface
                )
            }
        }

        // Play Count Card
        StatCard(
            modifier = Modifier.weight(1f),
            gradientColors = listOf(palette.elevatedSurface, palette.surface)
        ) {
            Column {
                Text(
                    text = stringResource(R.string.details_plays),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.mutedText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.metric_integer, overview.totalPlayCount),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.onSurface
                )
            }
        }
    }

    // Secondary Stats Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Unique Tracks
        StatCard(modifier = Modifier.weight(1f)) {
            Column {
                Text(
                    stringResource(R.string.details_tracks),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText
                )
                Text(
                    stringResource(R.string.metric_integer, overview.uniqueTracksCount),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface
                )
            }
        }
        // Unique Artists
        StatCard(modifier = Modifier.weight(1f)) {
            Column {
                Text(
                    stringResource(R.string.spotlight_artists),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText
                )
                Text(
                    stringResource(R.string.metric_integer, overview.uniqueArtistsCount),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface
                )
            }
        }
        // Unique Albums
        StatCard(modifier = Modifier.weight(1f)) {
            Column {
                Text(
                    stringResource(R.string.stats_tab_albums),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText
                )
                Text(
                    stringResource(R.string.metric_integer, overview.uniqueAlbumsCount),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface
                )
            }
        }
    }
}

@Composable
fun HourlyChart(hourlyData: List<HourlyDistribution>) {
    val palette = LocalTempoPalette.current
    StatCard {
        Column {
            Text(
                text = stringResource(R.string.details_listening_activity),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.onSurface
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Simple Bar Chart
            val maxPlays = hourlyData.maxOfOrNull { it.playCount } ?: 1

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // We show 24 bars.
                // To keep it simple, we just iterate 0..23
                for (hour in 0..23) {
                    val data = hourlyData.find { it.hour == hour }
                    val count = data?.playCount ?: 0
                    val heightRatio = if (maxPlays > 0) count.toFloat() / maxPlays else 0f

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 1.dp)
                            .fillMaxHeight(heightRatio.coerceAtLeast(0.05f))
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                                    )
                                )
                            )
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "12 AM",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText,
                    fontSize = 10.sp
                )
                Text(
                    "6 AM",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText,
                    fontSize = 10.sp
                )
                Text(
                    "12 PM",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText,
                    fontSize = 10.sp
                )
                Text(
                    "6 PM",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.mutedText,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun InsightItem(insight: InsightCardData) {
    InsightCard(
        insight = insight,
        onCloseClick = null

    )
}
