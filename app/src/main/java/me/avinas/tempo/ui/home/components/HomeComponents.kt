package me.avinas.tempo.ui.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.tempoSemanticColors
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.TelemetryMiniCell
import me.avinas.tempo.ui.components.TrendLine
import me.avinas.tempo.ui.effects.tempoTiltSurface
import me.avinas.tempo.ui.theme.CaptionSmall
import me.avinas.tempo.ui.theme.DisplayFontFamily
import me.avinas.tempo.ui.theme.InsightMood
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoErrorDeep
import me.avinas.tempo.ui.theme.TempoInfo
import me.avinas.tempo.ui.theme.TempoSky
import me.avinas.tempo.ui.theme.premiumClickable

@Composable
fun HeroCard(
    listeningTime: String,
    timeChangePercent: Double?,
    trendDurationsMs: List<Long>,
    selectedRange: TimeRange,
    dailyLabels: List<String> = emptyList(),
    dailyAvgMs: Long = 0L,
    activeDays: Int = 0,
    totalDays: Int = 0,
    peakDayMs: Long = 0L,
    modifier: Modifier = Modifier
) {
    val appearancePalette = LocalTempoPalette.current
    val trendData = remember(trendDurationsMs) {
        // Float coordinates are only for drawing, never for duration labels.
        trendDurationsMs.map { it.toFloat() / 60_000f }
    }
    var selectedIndex by remember(selectedRange, dailyLabels) { mutableStateOf<Int?>(null) }
    val scrubbingTimeMs = selectedIndex?.let { trendDurationsMs.getOrNull(it) }
    val scrubbingLabel = selectedIndex?.let { dailyLabels.getOrNull(it) }

    val dailyAvgFormatted = me.avinas.tempo.ui.stats.displayStatsDuration(dailyAvgMs)
    val peakFormatted = me.avinas.tempo.ui.stats.displayStatsDuration(peakDayMs)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, appearancePalette.border.copy(alpha = 0.75f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = stringResource(R.string.stats_period_listening_time),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Large Hero Metric with DisplayFontFamily
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = scrubbingTimeMs?.let {
                        me.avinas.tempo.ui.stats.displayStatsDuration(it)
                    } ?: listeningTime,
                    style = MaterialTheme.typography.displayMediumEmphasized,
                    color = appearancePalette.onSurface
                )

                if (scrubbingLabel != null) {
                    Text(
                        text = stringResource(R.string.list_bullet_item, scrubbingLabel),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = appearancePalette.mutedText,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }

            if (timeChangePercent != null && selectedRange != TimeRange.ALL_TIME) {
                Spacer(modifier = Modifier.height(6.dp))
                val change = timeChangePercent.toInt()
                Text(
                    text = stringResource(
                        R.string.home_listening_period_change,
                        if (change > 0) "+$change%" else "$change%"
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Secondary Telemetry Metrics Row
            if (trendData.isNotEmpty()) {
                // Hairline separator
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(appearancePalette.border.copy(alpha = 0.45f))
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryMiniCell(
                        label = stringResource(R.string.tempo_daily_avg),
                        value = dailyAvgFormatted,
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(0.8.dp)
                            .background(appearancePalette.border.copy(alpha = 0.45f))
                    )

                    TelemetryMiniCell(
                        label = stringResource(R.string.tempo_active_days),
                        value = "$activeDays / $totalDays",
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(0.8.dp)
                            .background(appearancePalette.border.copy(alpha = 0.45f))
                    )

                    TelemetryMiniCell(
                        label = stringResource(R.string.tempo_peak_day),
                        value = peakFormatted,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Chart Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                ) {
                    if (dailyLabels.isNotEmpty() && trendData.size == dailyLabels.size) {
                        InteractiveTrendLine(
                            dataPoints = trendData,
                            labels = dailyLabels,
                            modifier = Modifier.fillMaxSize(),
                            lineColor = MaterialTheme.colorScheme.primary,
                            fillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            strokeWidth = 3.dp,
                            inspectedIndex = selectedIndex,
                            onIndexSelected = { selectedIndex = it },
                            onSelectionCleared = { selectedIndex = null }
                        )
                    } else {
                        TrendLine(
                            dataPoints = trendData,
                            modifier = Modifier.fillMaxSize(),
                            lineColor = MaterialTheme.colorScheme.primary,
                            fillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            strokeWidth = 3.dp
                        )
                    }
                }
                if (dailyLabels.isNotEmpty() && trendData.size == dailyLabels.size) {
                    TrendValues(
                        dailyLabels,
                        trendDurationsMs,
                        selectedRange,
                        selectedIndex ?: 0
                    ) { selectedIndex = it }
                }
            }
            if (selectedRange == TimeRange.TODAY || selectedRange == TimeRange.THIS_WEEK) {
                Text(
                    text = stringResource(R.string.home_session_start_attribution),
                    style = CaptionSmall,
                    color = appearancePalette.mutedText
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendValues(
    labels: List<String>,
    points: List<Long>,
    range: TimeRange,
    selectedIndex: Int,
    select: (Int) -> Unit
) {
    var expanded by rememberSaveable(range) { mutableStateOf(false) }

    TempoActionButton(
        label = stringResource(
            if (expanded) R.string.home_trend_hide_values else R.string.home_trend_show_values
        ),
        onClick = { expanded = !expanded },
        priority = TempoActionPriority.TERTIARY,
        modifier = Modifier.heightIn(min = TempoSpacing.touchTarget)
    )
    if (expanded) {
        val index = selectedIndex.coerceIn(labels.indices)
        Text(
            text = stringResource(
                R.string.home_trend_formatted_value,
                labels[index],
                me.avinas.tempo.ui.stats.displayStatsDuration(points[index])
            ),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
            color = LocalTempoPalette.current.onSurface
        )
        if (labels.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TempoActionButton(
                    label = stringResource(R.string.home_trend_previous),
                    onClick = { select(index - 1) },
                    enabled = index > 0,
                    priority = TempoActionPriority.TERTIARY,
                    modifier = Modifier.heightIn(min = TempoSpacing.touchTarget)
                )
                TempoActionButton(
                    label = stringResource(R.string.how_it_works_next),
                    onClick = { select(index + 1) },
                    enabled = index < labels.lastIndex,
                    priority = TempoActionPriority.TERTIARY,
                    modifier = Modifier.heightIn(min = TempoSpacing.touchTarget)
                )
            }
        }
    }
}

@Composable
private fun SpotlightRing(
    albumArtUrl: String?,
    viewed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (viewed) {
        ViewedSpotlightRing(
            albumArtUrl = albumArtUrl,
            onClick = onClick,
            modifier = modifier
        )
    } else {
        ActiveSpotlightRing(
            albumArtUrl = albumArtUrl,
            onClick = onClick,
            modifier = modifier
        )
    }
}

@Composable
private fun ActiveSpotlightRing(
    albumArtUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearancePalette = LocalTempoPalette.current
    val storyAccessibilityLabel = stringResource(R.string.spotlight_view_story)
    // Spotlight's story indicator does not need permanent GPU animation.

    val scheme = MaterialTheme.colorScheme
    val semantic = tempoSemanticColors
    val storyGradient = listOf(
        appearancePalette.accent,
        semantic.info,
        scheme.secondary,
        scheme.tertiary,
        semantic.warning,
        appearancePalette.accent
    )
    val sweepGradientBrush = remember(storyGradient) {
        Brush.sweepGradient(storyGradient)
    }

    Box(
        modifier = modifier
            .size(62.dp)
            .semantics {
                contentDescription = storyAccessibilityLabel
                role = Role.Button
            }
            .premiumClickable(onClick = onClick, pressedScale = 0.94f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val outerStroke = 2.2.dp.toPx()
            val ringRadius = (size.minDimension - outerStroke) / 2f

            // Ambient radial aura/glow behind the ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        appearancePalette.accent.copy(alpha = 0.13f),
                        scheme.tertiary.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    radius = size.minDimension / 2f
                ),
                radius = size.minDimension / 2f,
                center = center
            )

            // Still multi-tonal, now stable while Home is idle.
            drawCircle(
                brush = sweepGradientBrush,
                style = Stroke(width = outerStroke),
                radius = ringRadius,
                center = center
            )
        }

        // Inner circular avatar with intentional dark separator border
        SpotlightAvatarContent(
            albumArtUrl = albumArtUrl,
            modifier = Modifier.size(50.dp)
        )

        // Interactive "Play Story" badge
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 1.dp, y = 1.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(appearancePalette.elevatedSurface)
                .padding(1.8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .size(11.dp)
                    .offset(x = 0.5.dp) // Optical center compensation for play triangle
            )
        }
    }
}

@Composable
private fun ViewedSpotlightRing(
    albumArtUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val storyAccessibilityLabel = stringResource(R.string.spotlight_view_story)
    Box(
        modifier = modifier
            .size(62.dp)
            .semantics {
                contentDescription = storyAccessibilityLabel
                role = Role.Button
            }
            .premiumClickable(onClick = onClick, pressedScale = 0.94f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val outerStroke = 1.2.dp.toPx()
            val ringRadius = (size.minDimension - outerStroke) / 2f

            // Calm, elegant, thin muted ring
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                style = Stroke(width = outerStroke),
                radius = ringRadius,
                center = center
            )
        }

        // Inner circular avatar with intentional dark separator border
        SpotlightAvatarContent(
            albumArtUrl = albumArtUrl,
            modifier = Modifier.size(50.dp)
        )
    }
}

@Composable
private fun SpotlightAvatarContent(albumArtUrl: String?, modifier: Modifier = Modifier) {
    val appearancePalette = LocalTempoPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(appearancePalette.elevatedSurface)
            .border(2.dp, appearancePalette.elevatedSurface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!albumArtUrl.isNullOrBlank()) {
            CachedAsyncImage(
                imageUrl = albumArtUrl,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
                contentScale = ContentScale.Crop,
                targetSizeDp = 100
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                appearancePalette.accent.copy(alpha = 0.20f),
                                appearancePalette.elevatedSurface
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = appearancePalette.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun SpotlightStoryCard(
    onClick: () -> Unit,
    onRingClick: () -> Unit,
    albumArtUrl: String? = null,
    storyAvailable: Boolean = true,
    storyViewed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = me.avinas.tempo.ui.components.appearanceCardShape()
    // One tonal overlay follows every palette, including dynamic wallpaper
    // and Light / OLED modes. Key the brush to colors so live preview works.
    val tint = remember(colors.primary, colors.secondary, colors.tertiary) {
        Brush.linearGradient(
            listOf(
                colors.primary.copy(alpha = 0.15f),
                colors.secondary.copy(alpha = 0.07f),
                colors.tertiary.copy(alpha = 0.10f)
            )
        )
    }
    Box(
        modifier = modifier.tempoTiltSurface().fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .background(tint)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), shape)
            .premiumClickable(onClick = onClick, pressedScale = 0.98f)
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (storyAvailable) {
                SpotlightRing(
                    albumArtUrl = albumArtUrl,
                    viewed = storyViewed,
                    onClick = onRingClick
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_spotlight_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colors.onSurface,
                    maxLines = 2
                )
                Text(
                    text = stringResource(R.string.home_spotlight_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2
                )
            }
            // A static Material polygon is distinctive without a looping
            // animation or GPU blur pass on the Home scroll surface.
            Surface(
                modifier = Modifier.size(42.dp),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * An adaptive, tonal four-part listening digest. Content stays readable in
 * Light, Dark and OLED: no hardcoded white-on-translucent text.
 */
private data class WeekDigestSpec(
    val label: String,
    val value: String,
    val icon: ImageVector,
    val tone: me.avinas.tempo.ui.components.TempoTileTone,
    val imageUrl: String? = null
)

/** The weekly digest is an actual visual recap, not four generic black cards. */
@Composable
fun WeekInReviewGrid(
    topArtistName: String?,
    topArtistImage: String?,
    topTrackName: String?,
    topTrackImage: String?,
    totalHours: String,
    newDiscoveries: Int,
    modifier: Modifier = Modifier
) {
    val tiles = listOf(
        WeekDigestSpec(
            stringResource(R.string.home_top_artist),
            topArtistName ?: "—",
            Icons.Rounded.Person,
            me.avinas.tempo.ui.components.TempoTileTone.ROSE,
            topArtistImage
        ),
        WeekDigestSpec(
            stringResource(R.string.home_listen_time),
            totalHours,
            Icons.Default.Timer,
            me.avinas.tempo.ui.components.TempoTileTone.SKY
        ),
        WeekDigestSpec(
            stringResource(R.string.desktop_stats_top_track),
            topTrackName ?: "—",
            Icons.Rounded.MusicNote,
            me.avinas.tempo.ui.components.TempoTileTone.LILAC,
            topTrackImage
        ),
        WeekDigestSpec(
            stringResource(R.string.home_new_finds),
            newDiscoveries.toString(),
            Icons.Default.Explore,
            me.avinas.tempo.ui.components.TempoTileTone.AQUA
        )
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.home_week_review),
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = weekDigestColumns(
                maxWidth.value,
                androidx.compose.ui.platform.LocalDensity.current.fontScale
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (columns == 2) {
                    tiles.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { tile ->
                                WeekDigestTile(tile, Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    tiles.forEach { tile -> WeekDigestTile(tile, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WeekDigestTile(spec: WeekDigestSpec, modifier: Modifier) {
    val swatch = me.avinas.tempo.ui.components.tempoTileSwatch(spec.tone)
    Surface(
        modifier = modifier.heightIn(min = 160.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = swatch.container,
        contentColor = swatch.foreground
    ) {
        Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)) {
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .offset(x = 27.dp, y = 34.dp)
                    .size(95.dp)
                    .background(swatch.foreground.copy(alpha = 0.06f), swatch.shape)
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = swatch.shape,
                    color = swatch.iconContainer,
                    contentColor = swatch.foreground,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (!spec.imageUrl.isNullOrBlank()) {
                            CachedAsyncImage(
                                imageUrl = spec.imageUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().clip(swatch.shape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                spec.icon,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Text(
                    text = spec.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = swatch.foreground.copy(alpha = 0.80f),
                    maxLines = 2
                )
                Text(
                    text = spec.value,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = swatch.foreground,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DiscoverySection(
    discoveryStats: me.avinas.tempo.data.stats.DiscoveryStats?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.home_ready_discover),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
        )

        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val newArtists = discoveryStats?.newArtistsCount ?: 0
            val newTracks = discoveryStats?.newTracksCount ?: 0
            val varietyScore = ((discoveryStats?.varietyScore ?: 0.0) * 10).toInt()

            DiscoveryCard(
                title = stringResource(R.string.home_found_artists, newArtists),
                subtitle = stringResource(R.string.home_expand_horizon),
                icon = Icons.Default.Explore,
                color = TempoSky,
                backgroundColor = TempoInfo.copy(alpha = 0.2f)
            )

            DiscoveryCard(
                title = stringResource(R.string.home_discovered_tracks, newTracks),
                subtitle = stringResource(R.string.home_fresh_beats),
                icon = Icons.Default.History,
                color = TempoError,
                backgroundColor = TempoErrorDeep.copy(alpha = 0.2f)
            )

            DiscoveryCard(
                title = stringResource(R.string.home_variety_score, varietyScore),
                subtitle = stringResource(R.string.home_how_unique),
                icon = Icons.Default.Fingerprint,
                color = InsightMood,
                backgroundColor = InsightMood.copy(alpha = 0.2f)
            )
        }
    }
}

@Composable
fun DiscoveryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    backgroundColor: Color
) {
    Surface(
        modifier = Modifier.width(208.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(color.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun HabitInsights(insights: List<HabitInsightData>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.home_habits_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 16.dp, start = 4.dp)
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            insights.forEach { insight ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(insight.iconBgColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = insight.icon,
                                contentDescription = null,
                                tint = insight.iconColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = insight.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = insight.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

data class HabitInsightData(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconColor: Color,
    val iconBgColor: Color,
    val gradient: List<Color>
)
