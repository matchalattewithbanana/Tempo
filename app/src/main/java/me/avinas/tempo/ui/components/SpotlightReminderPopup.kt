package me.avinas.tempo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.avinas.tempo.designsystem.TempoMotion
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.ui.spotlight.SpotlightPeriodFormatter
import me.avinas.tempo.ui.theme.*

enum class SpotlightReminderType {
    WEEKLY,
    MONTHLY,
    YEARLY
}

/**
 * Dialog prompting the user to view their weekly, monthly, or yearly Spotlight story
 * once new listening data is ready.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpotlightReminderPopup(
    type: SpotlightReminderType,
    timeRange: TimeRange? = null,
    onDismiss: () -> Unit,
    onViewStory: () -> Unit
) {
    val reduceMotion = rememberReducedMotion()
    val effects = TempoMotion.effects<Float>()
    val spatial = TempoMotion.spatial<Float>()
    var visible by remember { mutableStateOf(false) }
    var actionDispatched by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { visible = true }

    val targetTimeRange = timeRange ?: when (type) {
        SpotlightReminderType.WEEKLY -> TimeRange.THIS_WEEK
        SpotlightReminderType.MONTHLY -> TimeRange.THIS_MONTH
        SpotlightReminderType.YEARLY -> TimeRange.THIS_YEAR
    }
    val targetPeriodLabel = remember(targetTimeRange) {
        SpotlightPeriodFormatter.periodLabel(targetTimeRange)
    }
    val actionText = if (targetTimeRange == TimeRange.TODAY || targetTimeRange == TimeRange.ALL_TIME) {
        stringResource(R.string.spotlight_view_story)
    } else {
        stringResource(R.string.spotlight_view_story_for, targetPeriodLabel)
    }

    val (kickerText, title, subtitle, accentColor) = when (type) {
        SpotlightReminderType.WEEKLY -> Quad(
            stringResource(R.string.spotlight_reminder_weekly_kicker),
            stringResource(R.string.spotlight_reminder_weekly_title),
            stringResource(R.string.spotlight_reminder_weekly_desc, targetPeriodLabel),
            TempoPrimary
        )
        SpotlightReminderType.MONTHLY -> Quad(
            stringResource(R.string.spotlight_reminder_monthly_kicker),
            stringResource(R.string.spotlight_reminder_monthly_title),
            stringResource(R.string.spotlight_reminder_monthly_desc, targetPeriodLabel),
            TempoAccent
        )
        SpotlightReminderType.YEARLY -> Quad(
            stringResource(R.string.spotlight_reminder_yearly_kicker),
            stringResource(R.string.spotlight_reminder_yearly_title),
            stringResource(R.string.spotlight_reminder_yearly_desc, targetPeriodLabel),
            TempoPrimary
        )
    }

    fun dispatchAction(action: () -> Unit) {
        if (actionDispatched) return
        actionDispatched = true
        action()
    }

    Dialog(
        onDismissRequest = { dispatchAction(onDismiss) },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        AnimatedVisibility(
            visible = visible || reduceMotion,
            enter = if (reduceMotion) EnterTransition.None else fadeIn(animationSpec = effects),
            exit = ExitTransition.None
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = visible || reduceMotion,
                    enter = if (reduceMotion) {
                        EnterTransition.None
                    } else {
                        scaleIn(initialScale = 0.90f, animationSpec = spatial) +
                            fadeIn(animationSpec = effects)
                    },
                    exit = ExitTransition.None
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .padding(horizontal = 16.dp)
                    ) {
                        TempoDialogSurface {
                            Spacer(modifier = Modifier.height(4.dp))

                            // Top Kicker Pill
                            Box(
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.large)
                                    .background(accentColor.copy(alpha = 0.08f))
                                    .border(1.dp, accentColor.copy(alpha = 0.20f), MaterialTheme.shapes.large)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = kickerText,
                                    style = KickerSmall,
                                    color = accentColor,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Clean single-tile celebration emblem
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(accentColor.copy(alpha = 0.10f))
                                    .border(1.dp, accentColor.copy(alpha = 0.22f), MaterialTheme.shapes.medium),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TempoIcons.SparkleBurst,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // Display Headline
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Subtitle
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                lineHeight = 21.sp,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            Spacer(modifier = Modifier.height(18.dp))

                            // Feature Preview Pills
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SpotlightFeatureChip(text = stringResource(R.string.details_top_songs))
                                SpotlightFeatureChip(text = stringResource(R.string.spotlight_reminder_sonic_aura))
                                SpotlightFeatureChip(text = stringResource(R.string.spotlight_reminder_listening_stats))
                            }

                            Spacer(modifier = Modifier.height(26.dp))

                            TempoDialogPrimaryButton(
                                text = actionText,
                                onClick = { dispatchAction(onViewStory) },
                                icon = TempoIcons.SparkleBurst,
                                containerColor = accentColor,
                                contentColor = TextOnAccent
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            TempoDialogSecondaryButton(
                                text = stringResource(R.string.rate_not_now),
                                onClick = { dispatchAction(onDismiss) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightFeatureChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.5.dp, GlassBorderSoft, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            fontWeight = FontWeight.Medium
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
