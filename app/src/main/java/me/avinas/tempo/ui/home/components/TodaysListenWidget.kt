package me.avinas.tempo.ui.home.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import me.avinas.tempo.R
import me.avinas.tempo.data.stats.HourlyDistribution
import me.avinas.tempo.data.stats.ListeningOverview
import me.avinas.tempo.data.stats.PeriodComparison
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.data.stats.TopTrack
import me.avinas.tempo.designsystem.TempoTypography
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.theme.CaptionSmall
import me.avinas.tempo.ui.theme.DisplayFontFamily
import me.avinas.tempo.ui.theme.KickerSmall
import me.avinas.tempo.ui.theme.premiumClickable
import me.avinas.tempo.ui.util.displayClockDuration

/**
 * Today's listening summary card showing total listening time, play count,
 * hourly activity equalizer wave, and the top track or artist.
 */
@Composable
fun TodaysListenWidget(
    todayOverview: ListeningOverview?,
    topTrack: TopTrack?,
    topArtist: TopArtist?,
    hourlyDistribution: List<HourlyDistribution>,
    periodComparison: PeriodComparison? = null,
    onTrackClick: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onMoreInsightsClick: (() -> Unit)? = null,
    onOpenOverview: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val totalPlays = todayOverview?.totalPlayCount ?: 0
    if (totalPlays <= 0) return

    val overviewAction = onOpenOverview ?: onMoreInsightsClick

    val currentDateLabel = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("MMM d", Locale.US)).uppercase()
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = overviewAction != null,
                onClickLabel = "Open today's overview"
            ) { overviewAction?.invoke() },
        shape = MaterialTheme.shapes.extraLarge,
        accentColor = MaterialTheme.colorScheme.primary,
        accentStrength = 0.05f,
        variant = GlassCardVariant.Obsidian,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // ─── Upper Zone: Metric & Day Cadence Wave (Side-by-Side) ───
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Kicker + Headline Time + Volume subtitle
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Kicker line with trend
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.daily_comparison_today_value,
                                currentDateLabel
                            ).uppercase(),
                            style = KickerSmall,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 0.7.sp
                        )

                        Text(
                            text = stringResource(R.string.sample_middle_dot),
                            style = CaptionSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        DayOverDayTrendInline(
                            periodComparison = periodComparison
                        )
                    }

                    // Headline listening time
                    Text(
                        text = me.avinas.tempo.ui.stats.displayStatsDuration(
                            todayOverview?.totalListeningTimeMs ?: 0
                        ),
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        lineHeight = 29.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Volume summary
                    // A play is an event; a track is a distinct recording. Never
                    // substitute play count for unique-track count in the label.
                    val tracksCount = todayOverview?.uniqueTracksCount ?: 0
                    val playsLabel = pluralStringResource(
                        R.plurals.widget_play_count,
                        totalPlays,
                        totalPlays
                    )
                    Text(
                        text = if (tracksCount > 0) {
                            stringResource(
                                R.string.home_play_track_summary,
                                playsLabel,
                                pluralStringResource(
                                    R.plurals.home_tracks,
                                    tracksCount,
                                    tracksCount
                                )
                            )
                        } else {
                            playsLabel
                        },
                        style = CaptionSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Right: Compact Day Cadence Equalizer
                CompactDayCadenceEqualizer(
                    hourlyDistribution = hourlyDistribution,
                    modifier = Modifier
                        .width(116.dp)
                        .height(46.dp)
                )
            }

            // ─── Subtle Hairline Divider ───
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.outlineVariant,
                                MaterialTheme.colorScheme.outlineVariant,
                                Color.Transparent
                            )
                        )
                    )
            )

            // ─── Lower Zone: Unboxed Media Row (Track or Artist) ───
            if (topTrack != null) {
                CompactTrackRow(
                    track = topTrack,
                    onClick = onTrackClick
                )
            } else if (topArtist != null) {
                CompactArtistRow(
                    artist = topArtist,
                    onClick = onArtistClick
                )
            } else {
                CompactRecapFooter(
                    totalPlays = totalPlays,
                    todayOverview = todayOverview,
                    onOpenOverview = overviewAction
                )
            }
        }
    }
}

/**
 * Inline trend delta indicator.
 */
@Composable
private fun DayOverDayTrendInline(periodComparison: PeriodComparison?) {
    if (periodComparison != null) {
        val timeChange = periodComparison.timeChangePercent
        when {
            timeChange > 0.5 -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = stringResource(
                            R.string.metric_plus_percent,
                            timeChange.roundToInt()
                        ),
                        style = CaptionSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            timeChange < -0.5 -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = stringResource(
                            R.string.metric_minus_percent,
                            abs(timeChange).roundToInt()
                        ),
                        style = CaptionSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.TrendingFlat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_even),
                        style = CaptionSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        Text(
            text = stringResource(R.string.period_today),
            style = CaptionSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Compact, organic hourly cadence equalizer wave.
 */
@Composable
private fun CompactDayCadenceEqualizer(
    hourlyDistribution: List<HourlyDistribution>,
    modifier: Modifier = Modifier
) {
    val currentHour = remember { LocalTime.now().hour }
    // Hourly bars reflect persisted listening data immediately; no redraw-heavy
    // stagger or half-second replay each time the dashboard refreshes.

    val maxPlays = remember(hourlyDistribution) {
        hourlyDistribution.maxOfOrNull { it.playCount }?.coerceAtLeast(1) ?: 1
    }

    val startHour = remember(hourlyDistribution) {
        val firstActive =
            hourlyDistribution.filter { it.playCount > 0 }.minOfOrNull { it.hour } ?: 8
        firstActive.coerceAtMost(8).coerceAtLeast(0)
    }

    val endHour = remember(startHour, currentHour, hourlyDistribution) {
        val lastActive =
            hourlyDistribution.filter { it.playCount > 0 }.maxOfOrNull { it.hour } ?: currentHour
        maxOf(currentHour, lastActive, startHour + 9).coerceAtMost(23)
    }

    val hoursToShow = remember(startHour, endHour) {
        (startHour..endHour).toList()
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // The Bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            hoursToShow.forEach { hour ->
                val hourData = hourlyDistribution.find { it.hour == hour }
                val playCount = hourData?.playCount ?: 0
                val isCurrentHour = hour == currentHour
                val isPeak = playCount > 0 && playCount == maxPlays

                val normalizedHeight = if (playCount > 0) {
                    (playCount.toFloat() / maxPlays).coerceIn(0.15f, 1f)
                } else {
                    0.08f
                }
                val barBrush: Brush = when {
                    (isCurrentHour || isPeak) && playCount > 0 -> SolidColor(
                        MaterialTheme.colorScheme.primary
                    )
                    playCount > 0 -> {
                        val alpha = (0.7f + 0.3f * (playCount.toFloat() / maxPlays)).coerceIn(
                            0.6f,
                            1f
                        )
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = alpha),
                                MaterialTheme.colorScheme.primary.copy(alpha = alpha * 0.85f)
                            )
                        )
                    }
                    isCurrentHour -> {
                        SolidColor(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    }
                    else -> {
                        SolidColor(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(normalizedHeight)
                        .clip(
                            RoundedCornerShape(
                                topStart = 2.dp,
                                topEnd = 2.dp,
                                bottomStart = 1.dp,
                                bottomEnd = 1.dp
                            )
                        )
                        .background(barBrush)
                )
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        // Time axis labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatHourLabel(startHour),
                style = CaptionSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.2.sp
            )

            Text(
                text = if (endHour == currentHour) {
                    stringResource(R.string.home_now).uppercase()
                } else {
                    formatHourLabel(endHour)
                },
                style = CaptionSmall,
                fontSize = 10.sp,
                fontWeight = if (endHour == currentHour) FontWeight.Bold else FontWeight.Normal,
                color = if (endHour ==
                    currentHour
                ) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                letterSpacing = 0.2.sp
            )
        }
    }
}

/**
 * Row displaying today's top track with album art and play metrics.
 */
@Composable
private fun CompactTrackRow(track: TopTrack, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (onClick != null) {
                    Modifier.premiumClickable(onClick = onClick, pressedScale = 0.98f)
                } else {
                    Modifier
                }
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Album art
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    MaterialTheme.shapes.medium
                )
        ) {
            CachedAsyncImage(
                imageUrl = track.albumArtUrl,
                contentDescription = "Album art for ${track.title}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholder = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
        }

        // Title, artist, and plays
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = stringResource(
                        if (track.playCount > 1) {
                            R.string.home_most_played
                        } else {
                            R.string.home_lead_track
                        }
                    ).uppercase(),
                    style = KickerSmall,
                    fontSize = TempoTypography.labelTiny.fontSize,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 0.6.sp
                )

                Text(
                    text = stringResource(R.string.sample_middle_dot),
                    style = CaptionSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = pluralStringResource(
                        R.plurals.widget_play_count,
                        track.playCount,
                        track.playCount
                    ),
                    style = CaptionSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (track.totalTimeMs > 0) {
                    Text(
                        text = stringResource(
                            R.string.metric_detail,
                            displayClockDuration(track.totalTimeMs)
                        ),
                        style = CaptionSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Circular chevron button
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                .border(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "View track details",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(10.dp)
            )
        }
    }
}

/**
 * Row displaying today's top artist with avatar and play metrics.
 */
@Composable
private fun CompactArtistRow(artist: TopArtist, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (onClick != null) {
                    Modifier.premiumClickable(onClick = onClick, pressedScale = 0.98f)
                } else {
                    Modifier
                }
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Circular artist photo
        CachedAsyncImage(
            imageUrl = artist.imageUrl,
            contentDescription = "Photo of ${artist.artist}",
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentScale = ContentScale.Crop,
            placeholder = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )

        // Artist name and stats
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = stringResource(R.string.home_top_artist).uppercase(),
                style = KickerSmall,
                fontSize = TempoTypography.labelTiny.fontSize,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.6.sp
            )
            Text(
                text = artist.artist,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = pluralStringResource(
                    R.plurals.home_plays_today,
                    artist.playCount,
                    artist.playCount
                ),
                style = CaptionSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Circular chevron button
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                .border(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "View artist details",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(10.dp)
            )
        }
    }
}

/**
 * Fallback recap row when neither top track nor top artist is present.
 */
@Composable
private fun CompactRecapFooter(
    totalPlays: Int,
    todayOverview: ListeningOverview?,
    onOpenOverview: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            val artistsCount = todayOverview?.uniqueArtistsCount ?: 0
            Text(
                text = if (artistsCount > 0) {
                    "$artistsCount artists active today"
                } else {
                    "Today's recap"
                },
                style = CaptionSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(100.dp))
                .clickable(enabled = onOpenOverview != null) { onOpenOverview?.invoke() }
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(R.string.home_recap),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(9.dp)
            )
        }
    }
}
