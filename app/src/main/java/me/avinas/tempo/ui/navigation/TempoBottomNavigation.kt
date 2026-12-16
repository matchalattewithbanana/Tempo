@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import me.avinas.tempo.R
import me.avinas.tempo.service.SpotifyBroadcastPresence
import me.avinas.tempo.ui.appearance.AppearanceNavigationStyle
import me.avinas.tempo.ui.appearance.AppearanceNowListening
import me.avinas.tempo.ui.appearance.shouldShowCompactStrip
import me.avinas.tempo.ui.components.AlbumArtImage
import me.avinas.tempo.ui.components.NowPlayingArtworkIdentity
import me.avinas.tempo.ui.components.NowPlayingArtworkViewModel
import me.avinas.tempo.ui.components.PLAYBACK_FRESH_MS
import me.avinas.tempo.ui.components.PlaybackStatusMark
import me.avinas.tempo.ui.components.playbackStatus
import me.avinas.tempo.ui.components.rememberPlaybackLabelTime
import me.avinas.tempo.ui.theme.LocalTempoAppearance

/**
 * Three stable destinations. Floating and expressive docks share a compact,
 * elevated surface with accessible selectable slots and theme-driven motion.
 * The standard bar remains full-width and reserves its own viewport space.
 *
 * No animation owns routing state or changes the size of a navigation slot.
 */
@Composable
fun TempoBottomNavigation(
    currentDestination: NavDestination?,
    onNavigateToHome: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val appearance = LocalTempoAppearance.current
    val showLabels = appearance.showNavigationLabels
    val style = appearance.navigationStyle
    val floating = style != AppearanceNavigationStyle.BAR
    val scheme = MaterialTheme.colorScheme
    val destinations = listOf(
        Triple(
            Screen.Home.route,
            R.drawable.material_symbol_home_filled to R.drawable.material_symbol_home,
            stringResource(R.string.nav_home)
        ),
        Triple(
            Screen.Stats.route,
            R.drawable.material_symbol_leaderboard_filled to R.drawable.material_symbol_leaderboard,
            stringResource(R.string.nav_stats)
        ),
        Triple(
            Screen.History.route,
            R.drawable.material_symbol_history to R.drawable.material_symbol_history,
            stringResource(R.string.nav_history)
        )
    )
    val actions = listOf(onNavigateToHome, onNavigateToStats, onNavigateToHistory)

    Column(modifier = modifier.fillMaxWidth()) {
        CompactNowPlayingStrip()
        Box(
            modifier = Modifier.fillMaxWidth().then(
                if (floating) {
                    Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)
                } else {
                    Modifier
                }
            ),
            contentAlignment = Alignment.Center
        ) {
            if (floating) {
                Surface(
                    modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurface,
                    border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.65f)),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == destination.first
                            } == true
                            val corner by animateDpAsState(
                                targetValue = if (selected) 15.dp else 24.dp,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                label = "dockShape"
                            )
                            val selectedColor = if (selected) {
                                scheme.onPrimary
                            } else {
                                scheme.onSurfaceVariant
                            }
                            val indicatorColor by animateColorAsState(
                                targetValue = if (selected) scheme.primary else Color.Transparent,
                                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                label = "dockColor"
                            )
                            val expressiveSelection =
                                selected && style == AppearanceNavigationStyle.EXPRESSIVE
                            val iconScale by animateFloatAsState(
                                targetValue = if (expressiveSelection) 1.08f else 1f,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                label = "dockIconScale"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 60.dp)
                                    .testTag("tempo_nav_$index")
                                    .selectable(
                                        selected = selected,
                                        role = Role.Tab,
                                        onClick = {
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.TextHandleMove
                                            )
                                            actions[index]()
                                        }
                                    )
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(width = 52.dp, height = 34.dp)
                                        .clip(RoundedCornerShape(corner))
                                        .background(indicatorColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (selected) {
                                                destination.second.first
                                            } else {
                                                destination.second.second
                                            }
                                        ),
                                        contentDescription = if (showLabels) {
                                            null
                                        } else {
                                            destination.third
                                        },
                                        tint = selectedColor,
                                        modifier = Modifier.size(24.dp).graphicsLayer {
                                            scaleX = iconScale
                                            scaleY = iconScale
                                        }
                                    )
                                }
                                if (showLabels) {
                                    Text(
                                        text = destination.third,
                                        style = if (selected) {
                                            MaterialTheme.typography.labelLargeEmphasized
                                        } else {
                                            MaterialTheme.typography.labelLarge
                                        },
                                        color = if (selected) {
                                            scheme.onSurface
                                        } else {
                                            scheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    color = scheme.surfaceContainer
                ) {
                    NavigationBar(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = Color.Transparent,
                        contentColor = scheme.onSurface,
                        windowInsets = NavigationBarDefaults.windowInsets,
                        tonalElevation = 0.dp
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == destination.first
                            } == true
                            // Material3's newer NavigationBar no longer provides
                            // NavigationBarItem. Explicitly sized selectable slots
                            // also avoid collapsing siblings at compact widths.
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 80.dp)
                                    .testTag("tempo_nav_$index")
                                    .selectable(
                                        selected = selected,
                                        role = Role.Tab,
                                        onClick = {
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.TextHandleMove
                                            )
                                            actions[index]()
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(MaterialTheme.shapes.extraLarge)
                                            .background(
                                                if (selected) {
                                                    scheme.secondaryContainer
                                                } else {
                                                    Color.Transparent
                                                }
                                            )
                                            .padding(horizontal = 20.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (selected) {
                                                    destination.second.first
                                                } else {
                                                    destination.second.second
                                                }
                                            ),
                                            contentDescription = if (showLabels) {
                                                null
                                            } else {
                                                destination.third
                                            },
                                            tint = if (selected) {
                                                scheme.onSecondaryContainer
                                            } else {
                                                scheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    if (showLabels) {
                                        Text(
                                            text = destination.third,
                                            style = if (selected) {
                                                MaterialTheme.typography.labelLargeEmphasized
                                            } else {
                                                MaterialTheme.typography.labelMedium
                                            },
                                            color = if (selected) {
                                                scheme.onSurface
                                            } else {
                                                scheme.onSurfaceVariant
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CompactNowPlayingStrip(modifier: Modifier = Modifier) {
    if (LocalTempoAppearance.current.nowListening != AppearanceNowListening.COMPACT) return
    val presence by SpotifyBroadcastPresence.presence.collectAsStateWithLifecycle()
    val current = presence ?: return
    val checkedAtMs = rememberPlaybackLabelTime(current.updatedAtMs)
    if (!shouldShowCompactStrip(
            AppearanceNowListening.COMPACT,
            current.title,
            current.updatedAtMs,
            checkedAtMs
        )
    ) {
        return
    }

    val artworkViewModel: NowPlayingArtworkViewModel = hiltViewModel()
    val artwork by artworkViewModel.artwork.collectAsStateWithLifecycle()
    val choice = artwork?.takeIf {
        it.identity == NowPlayingArtworkIdentity(
            current.packageName,
            current.title,
            current.artist,
            current.album
        )
    }
    val preferredArtwork = current.albumArtUri ?: choice?.localUrl
    val scheme = MaterialTheme.colorScheme
    val status = playbackStatus(
        playing = current.playing,
        fresh = checkedAtMs - current.updatedAtMs < PLAYBACK_FRESH_MS
    )
    val color = scheme.surfaceContainerHigh
    val foreground = scheme.onSurface
    val supportingForeground = scheme.onSurfaceVariant

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = color,
        contentColor = foreground
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AlbumArtImage(
                albumArtUrl = preferredArtwork ?: choice?.remoteUrl,
                localArtUrl = if (preferredArtwork != null) choice?.remoteUrl else null,
                contentDescription = null,
                targetSizePx = 128,
                placeholderEmoji = "♫",
                modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.medium)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = current.title,
                    color = foreground,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = current.artist,
                    color = supportingForeground,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(status.labelRes),
                    color = supportingForeground,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            PlaybackStatusMark(status, size = 32.dp)
        }
    }
}
