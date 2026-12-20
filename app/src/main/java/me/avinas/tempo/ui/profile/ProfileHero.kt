package me.avinas.tempo.ui.profile
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.UserLevel
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.theme.LevelRingSweepEnd
import me.avinas.tempo.ui.theme.LevelRingSweepMid
import me.avinas.tempo.ui.theme.LevelRingSweepStart
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.ui.util.observableLocale

@Composable
internal fun ProfileRetryMessage(onRetry: () -> Unit, retryEnabled: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.profile_load_failed),
            color = LocalTempoPalette.current.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        TextButton(onClick = onRetry, enabled = retryEnabled) {
            Text(stringResource(R.string.common_retry))
        }
    }
}

// These are layout decisions for Tempo, not official M3 breakpoint tokens.
// Keep narrow and accessibility typography behavior directly testable.
internal fun shouldStackProfileIdentity(compact: Boolean, fontScale: Float): Boolean =
    (compact && fontScale >= 1.3f) || fontScale >= 1.8f

internal fun shouldStackProfileMetrics(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 320f || fontScale >= 1.3f

// ──────────────────────────────────────────────────────────────
// Hero Profile Section
// ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeroProfileSection(
    userLevel: UserLevel,
    userTitle: String,
    userName: String,
    profileImagePath: String?,
    compact: Boolean = false,
    onEditProfile: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    var showProgress by rememberSaveable { mutableStateOf(false) }
    val rotation = animateFloatAsState(
        targetValue = if (showProgress) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(240, easing = FastOutSlowInEasing),
        label = "profileCardRotation"
    )
    // Compose a different face only at the midpoint. Frame updates stay in the layer.
    val progressVisible by remember(rotation, reducedMotion) {
        derivedStateOf { if (reducedMotion) showProgress else rotation.value >= 90f }
    }
    val tierAccent = getLevelTierAccent(userLevel.currentLevel)
    val stacked = shouldStackProfileIdentity(compact, LocalDensity.current.fontScale)
    val locale = observableLocale()
    val remaining = remember(locale, userLevel.xpRemaining) {
        String.format(locale, "%,d", userLevel.xpRemaining)
    }
    val total = remember(locale, userLevel.totalXp) {
        String.format(locale, "%,d", userLevel.totalXp)
    }

    Surface(
        modifier = Modifier.fillMaxWidth().graphicsLayer {
            val angle = rotation.value
            rotationY = if (reducedMotion) {
                0f
            } else if (angle < 90f) {
                angle
            } else {
                angle - 180f
            }
            cameraDistance = 16f * density
        },
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, tierAccent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (progressVisible) {
                Text(
                    text = stringResource(R.string.profile_level_progress),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = stringResource(R.string.share_profile_level, userLevel.currentLevel),
                    style = MaterialTheme.typography.bodyMedium
                )
                LinearProgressIndicator(
                    progress = { userLevel.levelProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.onSecondaryContainer
                )
                Text(
                    text = stringResource(R.string.profile_xp_to_next_level, remaining),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSecondaryContainer
                )
            } else {
                if (stacked) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileAvatar(userName, profileImagePath, onEditProfile)
                        ProfileIdentityText(
                            userName,
                            userTitle,
                            userLevel.currentLevel,
                            colors.onSecondaryContainer,
                            centered = true
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileAvatar(userName, profileImagePath, onEditProfile)
                        Box(Modifier.weight(1f)) {
                            ProfileIdentityText(
                                userName,
                                userTitle,
                                userLevel.currentLevel,
                                colors.onSecondaryContainer
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(
                        R.string.share_text_metric,
                        stringResource(R.string.profile_bento_total_xp),
                        total
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            TextButton(
                onClick = { showProgress = !showProgress },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    stringResource(
                        if (progressVisible) {
                            R.string.profile_card_show_identity
                        } else {
                            R.string.profile_card_show_progress
                        }
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileIdentityText(
    name: String,
    title: String,
    level: Int,
    foreground: Color,
    centered: Boolean = false
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleLargeEmphasized,
            fontWeight = FontWeight.Bold,
            color = foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start
        )
        Text(
            text = if (title.isNotBlank()) {
                stringResource(
                    R.string.share_text_metric,
                    stringResource(R.string.share_profile_level, level),
                    title
                )
            } else {
                stringResource(R.string.share_profile_level, level)
            },
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start
        )
    }
}

@Composable
private fun ProfileAvatar(userName: String, profileImagePath: String?, onEdit: () -> Unit) {
    val label = stringResource(R.string.profile_edit_identity)
    Box(Modifier.size(56.dp)) {
        Surface(
            onClick = onEdit,
            modifier = Modifier.fillMaxSize().semantics { contentDescription = label },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            if (profileImagePath.isNullOrBlank()) {
                Box(contentAlignment = Alignment.Center) {
                    Text(userName.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
                }
            } else {
                CachedAsyncImage(
                    imageUrl = profileImagePath,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    targetSizeDp = 56
                )
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomEnd).size(20.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(12.dp))
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────
// Summary Stats Block
// ──────────────────────────────────────────────────────────────

private data class ProfileMetricSpec(
    val value: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val supportingText: String? = null
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileProgressTile(spec: ProfileMetricSpec, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.heightIn(min = 104.dp),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = scheme.primary
            )
            Text(
                text = spec.value,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 2
            )
            spec.supportingText?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.error,
                    maxLines = 2
                )
            }
        }
    }
}

/** A compact listening streak overview; XP and levels live in the identity hero. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MasterStatMasthead(
    userLevel: UserLevel,
    currentStreak: Int,
    streakAtRisk: Boolean,
    hideStreaks: Boolean
) {
    if (hideStreaks) return
    val streakValue = androidx.compose.ui.res.pluralStringResource(
        R.plurals.profile_bento_streak_day,
        currentStreak.coerceAtLeast(0),
        currentStreak.coerceAtLeast(0)
    )
    val bestStreakValue = androidx.compose.ui.res.pluralStringResource(
        R.plurals.profile_bento_streak_day,
        userLevel.longestStreak.coerceAtLeast(0),
        userLevel.longestStreak.coerceAtLeast(0)
    )
    val metrics = listOf(
        ProfileMetricSpec(
            value = streakValue,
            label = stringResource(R.string.profile_bento_current_streak),
            icon = Icons.Rounded.LocalFireDepartment,
            supportingText = if (streakAtRisk) {
                stringResource(
                    R.string.profile_bento_streak_warning
                )
            } else {
                null
            }
        ),
        ProfileMetricSpec(
            value = bestStreakValue,
            label = stringResource(R.string.profile_bento_best_streak),
            icon = Icons.Rounded.Whatshot
        )
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val singleColumn = shouldStackProfileMetrics(maxWidth.value, LocalDensity.current.fontScale)
        if (singleColumn) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.forEach { metric ->
                    ProfileProgressTile(metric, Modifier.fillMaxWidth())
                }
            }
        } else {
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                metrics.forEach { metric ->
                    ProfileProgressTile(metric, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
internal fun StreakRiskBanner(minutesRemaining: Long) {
    val locale = observableLocale()
    val timeRemaining = remember(minutesRemaining, locale) {
        val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        val hours = minutesRemaining / 60
        val minutes = minutesRemaining % 60
        when {
            hours == 0L -> format.formatMeasures(Measure(minutes, MeasureUnit.MINUTE))
            minutes == 0L -> format.formatMeasures(Measure(hours, MeasureUnit.HOUR))
            else -> format.formatMeasures(
                Measure(hours, MeasureUnit.HOUR),
                Measure(minutes, MeasureUnit.MINUTE)
            )
        }
    }
    // A status warning needs a legible paired color, not an always-dark glass
    // card with accent-colored text that can disappear in light or OLED themes.
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = scheme.onErrorContainer,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.profile_bento_streak_warning),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onErrorContainer
                )
                Text(
                    text = stringResource(R.string.profile_streak_warning_message, timeRemaining),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onErrorContainer
                )
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────
// Segmented Tab Switcher
// ──────────────────────────────────────────────────────────────

/**
 * Native M3 Expressive tabs keep profile achievements and badges discoverable
 * and remove the old offset-indicator animation and extra compositing layers.
 */
@Composable
internal fun TabSwitcher(tabs: List<String>, selectedTab: Int, onTabSelected: (Int) -> Unit) {
    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        androidx.compose.material3.PrimaryTabRow(
            selectedTabIndex = selectedTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            tabs.forEachIndexed { index, title ->
                androidx.compose.material3.Tab(
                    selected = selectedTab == index,
                    onClick = { if (selectedTab != index) onTabSelected(index) },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center
                        )
                    }
                )
            }
        }
    }
}

// Level ring — shared with HomeScreen's compact header ring
@Composable
fun CompactLevelRing(progress: Float, level: Int, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val appearancePalette = LocalTempoPalette.current
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 4.dp.toPx()
            val radius = (this.size.minDimension - strokeWidth) / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            drawArc(
                color = Color.White.copy(alpha = 0.10f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            val sweep = 360f * progress.coerceIn(0f, 1f)
            if (sweep > 0.5f) {
                drawArc(
                    brush =
                    Brush.sweepGradient(
                        listOf(LevelRingSweepStart, LevelRingSweepMid, LevelRingSweepEnd),
                        center
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = "$level",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = appearancePalette.onSurface
        )
    }
}
