@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.profile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.stats.GamificationEngine
import me.avinas.tempo.designsystem.TempoShapes
import me.avinas.tempo.ui.components.CelebrationParticlesCanvas
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.theme.CaptionSmall
import me.avinas.tempo.ui.theme.DisplayFontFamily
import me.avinas.tempo.ui.theme.KickerSmall
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoWarning
import me.avinas.tempo.ui.theme.TempoWarningBright
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.ui.util.observableLocale

// Delegated celebration composables for backwards compatibility
@Composable
fun LevelUpCelebration(level: Int, onDismiss: () -> Unit) {
    LevelUpCelebrationOverlay(
        level = level,
        onDismiss = onDismiss
    )
}

@Composable
fun NewBadgeCelebrationOverlay(badges: List<Badge>, onDismiss: () -> Unit) {
    BadgeCelebrationOverlay(
        badges = badges,
        onDismiss = onDismiss
    )
}

@Composable
fun ConfettiEffect() {
    CelebrationParticlesCanvas()
}

// Detail overlay for a selected badge, showing star tier progress and criteria.
@Composable
fun BadgeDetailsOverlay(
    badge: Badge,
    onDismiss: () -> Unit,
    onShareBadge: ((Badge) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val appearancePalette = LocalTempoPalette.current
    val intrinsicColor = getUniqueBadgeColor(badge.badgeId)
    val rarity = GamificationEngine.getRarity(badge.badgeId)
    val rarityColor = getRarityColor(rarity)
    val isBeginner = badge.badgeId in GamificationEngine.BEGINNER_BADGES
    val def =
        remember(badge.badgeId) {
            GamificationEngine.ALL_BADGE_DEFINITIONS.firstOrNull { it.badgeId == badge.badgeId }
        }
    val reducedMotion = rememberReducedMotion()
    val animatedProgress by animateFloatAsState(
        targetValue = badge.progressFraction,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "badgeDetailProgress"
    )
    val badgeLocale = observableLocale()
    val earnedDate =
        remember(badge.earnedAt, badge.isEarned, badgeLocale) {
            if (badge.isEarned && badge.earnedAt > 0L) {
                SimpleDateFormat("MMM d, yyyy", badgeLocale)
                    .format(Date(badge.earnedAt))
            } else {
                null
            }
        }
    val xpEarned = GamificationEngine.getBadgeXpContribution(badge.badgeId, badge.stars)

    val motionSpec = if (reducedMotion) {
        snap<Float>()
    } else {
        MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    }
    val transition = remember(badge.badgeId, reducedMotion) {
        Animatable(if (reducedMotion) 1f else 0f)
    }
    val haptic = LocalHapticFeedback.current
    val dismiss by rememberUpdatedState(onDismiss)
    var isClosing by remember(badge.badgeId) { mutableStateOf(false) }

    LaunchedEffect(transition, isClosing) {
        if (isClosing) {
            if (!reducedMotion) transition.animateTo(0f, motionSpec)
            dismiss()
        } else if (!reducedMotion) {
            transition.animateTo(1f, motionSpec)
        }
    }

    val requestDismiss: () -> Unit = { if (reducedMotion) dismiss() else isClosing = true }
    ProfileModal(
        title = badge.name,
        onDismiss = requestDismiss,
        modifier = modifier.fillMaxSize().background(appearancePalette.surface)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .safeDrawingPadding()
                .graphicsLayer { alpha = transition.value.coerceIn(0f, 1f) }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            // Badge emblem
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Box(
                    modifier = Modifier.size(176.dp).background(
                        brush = Brush.radialGradient(
                            colors = listOf(intrinsicColor.copy(alpha = 0.18f), Color.Transparent)
                        ),
                        shape = CircleShape
                    )
                )
                Box(
                    modifier = Modifier.graphicsLayer {
                        val scale = 0.88f + 0.12f * transition.value.coerceIn(0f, 1f)
                        scaleX = scale
                        scaleY = scale
                    }
                ) {
                    BadgeEmblem(
                        badge = badge,
                        intrinsicColor = intrinsicColor,
                        modifier = Modifier.size(124.dp)
                    )
                }
            }

            // Badge details and criteria
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier =
                Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = badge.name,
                        style =
                        MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = appearancePalette.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = badge.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = appearancePalette.mutedText,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailsChip(
                            text = rarity.label.uppercase(observableLocale()),
                            color = rarityColor
                        )
                        DetailsChip(
                            text = getCategoryLabel(badge.category).uppercase(observableLocale()),
                            color = getCategoryColor(badge.category)
                        )
                        if (badge.isMaxed) DetailsChip(text = "MAXED", color = TempoWarningBright)
                    }
                }

                GlassCard(
                    variant = GlassCardVariant.Obsidian,
                    shape = MaterialTheme.shapes.extraLarge,
                    accentColor = intrinsicColor,
                    borderColor = intrinsicColor.copy(alpha = 0.32f),
                    borderWidth = 0.8.dp,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.profile_star_tiers).uppercase(),
                            style = KickerSmall,
                            fontWeight = FontWeight.Bold,
                            color = appearancePalette.mutedText,
                            letterSpacing = 1.4.sp
                        )

                        if (isBeginner) {
                            if (badge.isEarned) {
                                Text(
                                    text = stringResource(R.string.profile_unlocked).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = profileTextColor(intrinsicColor),
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = stringResource(
                                        R.string.profile_participation_badge_description
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appearancePalette.mutedText
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        R.string.metric_progress,
                                        badge.progress,
                                        badge.maxProgress
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appearancePalette.onSurface
                                )
                                BadgeProgressTrack(
                                    progress = animatedProgress,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = intrinsicColor
                                )
                            }
                        } else if (def != null) {
                            val remainingLabel = badgeRemainingLabel(badge.badgeId)
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (tier in 1..GamificationEngine.MAX_STARS) {
                                    val threshold = GamificationEngine.getStarThreshold(def, tier)
                                    val achieved = badge.stars >= tier
                                    val isNext = !achieved && badge.stars + 1 == tier
                                    val tierColor =
                                        when {
                                            achieved -> intrinsicColor
                                            isNext -> TempoWarningBright
                                            else -> appearancePalette.border
                                        }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (achieved) {
                                                Icons.Rounded.Star
                                            } else {
                                                Icons.Rounded.StarOutline
                                            },
                                            contentDescription = null,
                                            tint = profileIndicatorColor(
                                                tierColor,
                                                appearancePalette.surfaceSunken
                                            ),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(
                                                    R.string.profile_star_number,
                                                    tier
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (achieved || isNext) {
                                                    appearancePalette.onSurface
                                                } else {
                                                    appearancePalette.mutedText
                                                }
                                            )
                                            if (isNext) {
                                                val remaining = (threshold - badge.progress)
                                                    .coerceAtLeast(0)
                                                Text(
                                                    text = pluralStringResource(
                                                        remainingLabel,
                                                        remaining,
                                                        remaining
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = profileTextColor(TempoWarningBright),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Text(
                                            text = stringResource(
                                                R.string.profile_threshold,
                                                threshold
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (achieved) {
                                                profileTextColor(intrinsicColor)
                                            } else {
                                                appearancePalette.mutedText
                                            }
                                        )
                                    }
                                    if (isNext && !badge.isMaxed) {
                                        BadgeProgressTrack(
                                            progress = animatedProgress,
                                            modifier = Modifier.fillMaxWidth(),
                                            color = intrinsicColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (earnedDate != null) {
                        DetailsChip(text = "EARNED · $earnedDate", color = intrinsicColor)
                    }
                    if (xpEarned > 0) {
                        DetailsChip(text = "%,d XP".format(xpEarned), color = TempoWarning)
                    }
                }
            }
        }

        // Frosted tactile action bar at bottom: Share + Close
        Row(
            modifier =
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .graphicsLayer { alpha = transition.value.coerceIn(0f, 1f) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (badge.isEarned && onShareBadge != null) {
                Row(
                    modifier =
                    Modifier
                        .clip(TempoShapes.pill)
                        .background(appearancePalette.elevatedSurface)
                        .border(
                            0.8.dp,
                            profileIndicatorColor(intrinsicColor),
                            TempoShapes.pill
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShareBadge(badge)
                        }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = profileIndicatorColor(
                            intrinsicColor,
                            appearancePalette.elevatedSurface
                        ),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.profile_share_trophy),
                        style = CaptionSmall,
                        color = appearancePalette.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier =
                Modifier
                    .clip(TempoShapes.pill)
                    .background(appearancePalette.elevatedSurface)
                    .border(
                        0.8.dp,
                        profileIndicatorColor(appearancePalette.border),
                        TempoShapes.pill
                    )
                    .clickable(onClick = requestDismiss)
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = appearancePalette.mutedText,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.share_close),
                    style = CaptionSmall,
                    color = appearancePalette.mutedText,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun DetailsChip(text: String, color: Color, modifier: Modifier = Modifier) {
    val surface = color.copy(alpha = 0.14f).compositeOver(LocalTempoPalette.current.surface)
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = profileTextColor(color, surface),
        letterSpacing = 1.sp,
        modifier = modifier
            .clip(TempoShapes.pill)
            .background(surface)
            .border(0.8.dp, color.copy(alpha = 0.35f), TempoShapes.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

// Unit for star-tier thresholds, derived from the badge id's domain prefix.
@androidx.annotation.PluralsRes
private fun badgeRemainingLabel(badgeId: String): Int = when {
    badgeId.startsWith("plays_") || badgeId == "first_play" -> R.plurals.profile_remaining_plays
    badgeId.startsWith("time_") -> R.plurals.profile_remaining_hours
    badgeId.startsWith("streak_") -> R.plurals.profile_remaining_days
    badgeId.startsWith("artists_") -> R.plurals.profile_remaining_artists
    badgeId.startsWith("genres_") -> R.plurals.profile_remaining_genres
    badgeId == "night_owl" -> R.plurals.profile_remaining_late_night_plays
    badgeId == "early_bird" -> R.plurals.profile_remaining_early_plays
    badgeId == "marathon" -> R.plurals.profile_remaining_sessions
    badgeId.startsWith("level_") -> R.plurals.profile_remaining_level
    else -> R.plurals.profile_remaining_count
}
