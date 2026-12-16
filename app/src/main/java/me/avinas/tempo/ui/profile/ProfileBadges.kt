@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.stats.GamificationEngine
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.components.TempoEmblem
import me.avinas.tempo.ui.components.TempoEmblemStyle
import me.avinas.tempo.ui.theme.CaptionSmall
import me.avinas.tempo.ui.theme.InsightBinge
import me.avinas.tempo.ui.theme.InsightDanceability
import me.avinas.tempo.ui.theme.KickerSmall
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoInfo
import me.avinas.tempo.ui.theme.TempoSuccessDeep
import me.avinas.tempo.ui.theme.TempoWarning
import me.avinas.tempo.ui.theme.premiumClickable

internal fun getCategoryColor(category: String): Color =
    when (category) {
        "MILESTONE" -> TempoWarning
        "TIME" -> TempoInfo
        "STREAK" -> TempoError
        "DISCOVERY" -> TempoSuccessDeep
        "ENGAGEMENT" -> InsightDanceability
        "LEVEL" -> InsightBinge
        else -> Color.Gray
    }

@Composable
internal fun getCategoryLabel(category: String): String =
    when (category) {
        "MILESTONE" -> stringResource(R.string.profile_badge_category_milestones)
        "TIME" -> stringResource(R.string.profile_badge_category_time)
        "STREAK" -> stringResource(R.string.profile_badge_category_streaks)
        "DISCOVERY" -> stringResource(R.string.profile_badge_category_discovery)
        "ENGAGEMENT" -> stringResource(R.string.profile_badge_category_engagement)
        "LEVEL" -> stringResource(R.string.profile_badge_category_levels)
        else -> category
    }

// ──────────────────────────────────────────────────────────────
// Trophy Room (Badges) Section
// ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.badgeSection(
    filteredBadges: List<Badge>,
    categories: List<String>,
    selectedCategory: String?,
    onCategorySelected: (String?) -> Unit,
    onBadgeClick: (Badge) -> Unit,
    contentModifier: Modifier,
    badgeColumns: Int = 2,
    groupedBadges: Map<String, List<Badge>> = filteredBadges.groupBy { it.category }
) {
    item(key = "badges_header") {
        val appearancePalette = LocalTempoPalette.current
        val earnedCount = remember(filteredBadges) { filteredBadges.count { it.isEarned } }
        val totalCount = filteredBadges.size
        val totalStars = remember(filteredBadges) {
            ProfileUiState.computeTotalStars(filteredBadges)
        }
        val maxPossibleStars = remember(filteredBadges) {
            ProfileUiState.computeMaxPossibleStars(filteredBadges)
        }
        val spotlightBadge = remember(filteredBadges) { selectFeaturedBadge(filteredBadges) }
        val collectionProgress = if (totalCount == 0) 0f else earnedCount.toFloat() / totalCount
        val count = stringResource(R.string.profile_bento_badge_progress, earnedCount, totalCount)
        val subtitle = if (selectedCategory == null) count else stringResource(
            R.string.profile_badges_filtered_summary, getCategoryLabel(selectedCategory), count
        )

        Column(modifier = contentModifier) {
            Spacer(modifier = Modifier.height(24.dp))
            EditorialSectionHeader(
                title = stringResource(R.string.profile_bento_badge_collection),
                subtitle = subtitle,
                trailing = if (totalStars > 0) {
                    { StarsChip(total = totalStars, max = maxPossibleStars) }
                } else {
                    null
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            ProgressTrack(
                progress = collectionProgress,
                modifier = Modifier.fillMaxWidth(),
                color = TempoWarning
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Category Filter Chips
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onCategorySelected(null) },
                    label = { Text(stringResource(R.string.profile_badges_all)) },
                    colors =
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = appearancePalette.accent
                                    .copy(alpha = 0.14f),
                            containerColor = Color.Transparent,
                            labelColor = appearancePalette.mutedText,
                            selectedLabelColor = appearancePalette.onSurface
                        ),
                    border =
                        FilterChipDefaults.filterChipBorder(
                            borderColor = appearancePalette.border.copy(alpha = 0.65f),
                            selectedBorderColor = appearancePalette.accent.copy(alpha = 0.40f),
                            enabled = true,
                            selected = selectedCategory == null
                        )
                )
                categories.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { onCategorySelected(category) },
                        label = { Text(getCategoryLabel(category)) },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = appearancePalette.accent
                                    .copy(alpha = 0.14f),
                                containerColor = Color.Transparent,
                                labelColor = appearancePalette.mutedText,
                                selectedLabelColor = appearancePalette.onSurface
                            ),
                        border =
                            FilterChipDefaults.filterChipBorder(
                                borderColor = appearancePalette.border.copy(alpha = 0.65f),
                                selectedBorderColor = appearancePalette.accent.copy(alpha = 0.40f),
                                enabled = true,
                                selected = selectedCategory == category
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Featured Spotlight Achievement Card (inspired by SongDetails affinity spotlight)
            if (spotlightBadge != null) {
                SpotlightBadgeCard(
                    badge = spotlightBadge,
                    isAlmostThere = !spotlightBadge.isEarned,
                    onClick = { onBadgeClick(spotlightBadge) }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
    if (filteredBadges.isEmpty()) {
        item(key = "badges_empty") {
            Column(
                modifier = contentModifier.padding(top = 20.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TempoEmblem(
                    icon = Icons.Rounded.EmojiEvents,
                    size = 84.dp,
                    style = TempoEmblemStyle.DISCOVERY
                )
                Text(
                    text = stringResource(R.string.profile_no_badges),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
    groupedBadges.forEach { (category, badges) ->
        if (selectedCategory == null && category.isNotBlank()) {
            item(key = "badge-category-$category") {
                Row(
                    modifier = contentModifier.padding(top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = getCategoryLabel(category),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(
                            R.string.profile_bento_badge_progress,
                            badges.count { it.isEarned },
                            badges.size
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        items(
            items = badges.chunked(badgeColumns),
            key = { row -> "badge-row-${row.first().badgeId}" }
        ) { row ->
            Row(
                modifier = contentModifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { badge ->
                    BadgeTile(
                        badge,
                        onClick = { onBadgeClick(badge) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(badgeColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SpotlightBadgeCard(
    badge: Badge,
    isAlmostThere: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearancePalette = LocalTempoPalette.current
    val accent = if (isAlmostThere) appearancePalette.accent else TempoWarning
    val remaining = (badge.maxProgress - badge.progress).coerceAtLeast(0)
    val remainingLabel = "$remaining"
    val progressLabel = "${badge.progress} / ${badge.maxProgress}"
    val animatedProgress by animateFloatAsState(
        targetValue = badge.progressFraction,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "spotlightProgress"
    )

    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = modifier
                .fillMaxWidth()
                .premiumClickable(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                    pressedScale = 0.96f
                ),
        shape = MaterialTheme.shapes.largeIncreased,
        variant = GlassCardVariant.Obsidian,
        borderColor = accent.copy(alpha = 0.42f),
        borderWidth = 0.8.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent)
                    )
                    Text(
                        text = stringResource(
                            if (isAlmostThere) R.string.tempo_featured_almost_unlocked
                            else R.string.tempo_featured_next_tier
                        ),
                        style = KickerSmall,
                        fontWeight = FontWeight.Bold,
                        color = profileTextColor(accent),
                        letterSpacing = 1.2.sp,
                        fontSize = MaterialTheme.typography.labelSmall.fontSize
                    )
                }
                Text(
                    text = progressLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = appearancePalette.mutedText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeEmblem(
                    badge = badge,
                    intrinsicColor = getUniqueBadgeColor(badge.badgeId),
                    modifier = Modifier.size(56.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = badge.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = appearancePalette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = badge.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = appearancePalette.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text =
                            if (isAlmostThere) {
                                stringResource(R.string.tempo_badge_remaining, remainingLabel)
                            } else {
                                stringResource(me.avinas.tempo.R.string.tempo_tier_achieved)
                            },
                        style = CaptionSmall,
                        color = appearancePalette.mutedText
                    )
                }
            }

            BadgeProgressTrack(
                progress = animatedProgress,
                modifier = Modifier.fillMaxWidth(),
                color = accent
            )
        }
    }
}

@Composable
private fun BadgeTile(
    badge: Badge,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = if (badge.isEarned) {
        stringResource(R.string.profile_unlocked)
    } else {
        stringResource(R.string.profile_badge_locked_progress, badge.progress, badge.maxProgress)
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .premiumClickable(onClick = onClick, pressedScale = 0.97f)
            .semantics { stateDescription = status },
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BadgeEmblem(
                badge = badge,
                intrinsicColor = getUniqueBadgeColor(badge.badgeId),
                modifier = Modifier.size(48.dp).clearAndSetSemantics { }
            )
            Text(
                text = badge.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (badge.isEarned) colors.onSurface else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Custom silhouette badge emblem with rarity metallic rim and enamel gradient face.
@Composable
internal fun BadgeEmblem(
    badge: Badge,
    intrinsicColor: Color,
    modifier: Modifier = Modifier
) {
    val isEarned = badge.isEarned
    val rarity = remember(badge.badgeId) { GamificationEngine.getRarity(badge.badgeId) }
    val rarityColor = remember(rarity) { getRarityColor(rarity) }
    val metal = remember(rarity) { getRarityMetal(rarity) }
    val glowAlpha = remember(isEarned, rarity) { if (isEarned) getRarityGlowAlpha(rarity) else 0f }
    val art = remember(badge.badgeId) { BadgeArt.artFor(badge.badgeId) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f

            val outerPath = BadgeSilhouettes.getPath(badge.badgeId, size, insetScale = 0.96f)
            val facePath = BadgeSilhouettes.getPath(badge.badgeId, size, insetScale = 0.81f)
            val hairlinePath = BadgeSilhouettes.getPath(badge.badgeId, size, insetScale = 0.74f)

            // Soft glow for EPIC+ rarity badges
            if (glowAlpha > 0f) {
                drawPath(
                    path = outerPath,
                    brush =
                        Brush.radialGradient(
                            colors = listOf(rarityColor.copy(alpha = glowAlpha), Color.Transparent),
                            center = center,
                            radius = radius * 1.15f
                        )
                )
            }

            // Metallic rim
            val rimBrush =
                if (rarity == GamificationEngine.BadgeRarity.MYTHIC && isEarned) {
                    Brush.sweepGradient(metal, center)
                } else {
                    Brush.linearGradient(
                        colors = metal,
                        start = Offset(size.width * 0.15f, 0f),
                        end = Offset(size.width * 0.85f, size.height)
                    )
                }
            drawPath(path = outerPath, brush = rimBrush)

            // Badge face gradient fill
            val faceBrush =
                if (isEarned) {
                    Brush.radialGradient(
                        colors =
                            listOf(
                                lerp(intrinsicColor, Color.White, 0.38f),
                                intrinsicColor,
                                lerp(intrinsicColor, Color.Black, 0.42f)
                            ),
                        center = Offset(center.x - radius * 0.3f, center.y - radius * 0.38f),
                        radius = radius * 1.35f
                    )
                } else {
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF2B2B31), Color(0xFF131317)),
                        center = Offset(center.x - radius * 0.25f, center.y - radius * 0.3f),
                        radius = radius * 1.2f
                    )
                }
            drawPath(path = facePath, brush = faceBrush)

            // Inner hairline border
            drawPath(
                path = hairlinePath,
                color = Color.White.copy(alpha = if (isEarned) 0.25f else 0.08f),
                style = Stroke(width = 1.dp.toPx())
            )

            // Static diagonal sheen highlight
            if (isEarned) {
                clipPath(facePath) {
                    rotate(degrees = -24f, pivot = center) {
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    colors =
                                        listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.16f),
                                            Color.Transparent
                                        )
                                ),
                            topLeft = Offset(center.x - radius * 0.8f, center.y - radius * 1.6f),
                            size = Size(radius * 0.65f, radius * 3.2f)
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = art,
            contentDescription = badge.name,
            tint = Color.White.copy(alpha = if (isEarned) 0.96f else 0.22f),
            modifier = Modifier.fillMaxSize(0.40f)
        )
    }
}

// Maps badge IDs to their base theme colors
internal fun getUniqueBadgeColor(badgeId: String): Color =
    when (badgeId) {
        "first_play" -> Color(0xFF10B981)
        "plays_100" -> Color(0xFF3B82F6)
        "plays_500" -> Color(0xFF8B5CF6)
        "plays_1000" -> Color(0xFFEC4899)
        "plays_5000" -> Color(0xFFF43F5E)
        "plays_10000" -> Color(0xFFEAB308)
        "time_1h" -> Color(0xFF06B6D4)
        "time_24h" -> Color(0xFF0EA5E9)
        "time_100h" -> Color(0xFF6366F1)
        "time_500h" -> Color(0xFFD946EF)
        "streak_7" -> Color(0xFFF97316)
        "streak_30" -> Color(0xFFEF4444)
        "streak_100" -> Color(0xFFDC2626)
        "streak_365" -> Color(0xFF991B1B)
        "artists_10" -> Color(0xFF14B8A6)
        "artists_50" -> Color(0xFF22C55E)
        "artists_100" -> Color(0xFF84CC16)
        "genres_10" -> Color(0xFFF59E0B)
        "genres_25" -> Color(0xFFD97706)
        "night_owl" -> Color(0xFF312E81)
        "early_bird" -> Color(0xFFFBBF24)
        "marathon" -> Color(0xFF4F46E5)
        "level_5" -> Color(0xFF6EE7B7)
        "level_10" -> Color(0xFF34D399)
        "level_25" -> Color(0xFF10B981)
        "level_50" -> Color(0xFF059669)
        "level_75" -> Color(0xFF047857)
        "level_100" -> Color(0xFF064E3B)
        else -> Color(0xFFA855F7)
    }

internal fun getRarityColor(rarity: GamificationEngine.BadgeRarity): Color =
    when (rarity) {
        GamificationEngine.BadgeRarity.COMMON -> Color(0xFF9CA3AF)
        GamificationEngine.BadgeRarity.RARE -> Color(0xFF3B82F6)
        GamificationEngine.BadgeRarity.EPIC -> Color(0xFFA855F7)
        GamificationEngine.BadgeRarity.LEGENDARY -> Color(0xFFF59E0B)
        GamificationEngine.BadgeRarity.MYTHIC -> Color(0xFFEC4899)
    }

/** The metal gradient of the coin rim, light struck from the upper left. */
internal fun getRarityMetal(rarity: GamificationEngine.BadgeRarity): List<Color> =
    when (rarity) {
        GamificationEngine.BadgeRarity.COMMON -> {
            listOf(Color(0xFFDCDFE4), Color(0xFF9CA3AB), Color(0xFF5F646B), Color(0xFFB9BDC3))
        }

        GamificationEngine.BadgeRarity.RARE -> {
            listOf(Color(0xFFF4F8FF), Color(0xFFC3D5EE), Color(0xFF8199BE), Color(0xFFE1EBF8))
        }

        GamificationEngine.BadgeRarity.EPIC -> {
            listOf(Color(0xFFFFF6D9), Color(0xFFF4CF6D), Color(0xFFBA8C20), Color(0xFFF1DE9E))
        }

        GamificationEngine.BadgeRarity.LEGENDARY -> {
            listOf(Color(0xFFFFEFEE), Color(0xFFF8C3CC), Color(0xFFC57486), Color(0xFFFFDCE1))
        }

        GamificationEngine.BadgeRarity.MYTHIC -> {
            listOf(
                Color(0xFFE4D4FF), Color(0xFFAEE9F7), Color(0xFFFBD3E9),
                Color(0xFFD8F5E3), Color(0xFFFDE9C8)
            )
        }
    }

internal fun getRarityGlowAlpha(rarity: GamificationEngine.BadgeRarity): Float =
    when (rarity) {
        GamificationEngine.BadgeRarity.COMMON -> 0f
        GamificationEngine.BadgeRarity.RARE -> 0f
        GamificationEngine.BadgeRarity.EPIC -> 0.20f
        GamificationEngine.BadgeRarity.LEGENDARY -> 0.30f
        GamificationEngine.BadgeRarity.MYTHIC -> 0.42f
    }
