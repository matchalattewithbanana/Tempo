package me.avinas.tempo.ui.home.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoModalSheet
import me.avinas.tempo.designsystem.TempoShapes
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.TempoDialogPrimaryButton
import me.avinas.tempo.ui.components.TempoDialogSecondaryButton
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.theme.GlassBorderSoft
import me.avinas.tempo.ui.theme.GoldPrimary
import me.avinas.tempo.ui.theme.KickerSmall
import me.avinas.tempo.ui.theme.TempoPrimary
import me.avinas.tempo.ui.theme.TempoSurfaceDialog
import me.avinas.tempo.ui.theme.TextOnAccent
import me.avinas.tempo.ui.theme.TextPrimary
import me.avinas.tempo.ui.theme.TextQuaternary
import me.avinas.tempo.ui.theme.TextSecondary
import me.avinas.tempo.ui.theme.rememberReducedMotion

/**
 * Bottom sheet prompting the user for a 1-5 star rating before opening Google Play.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RateAppBottomSheet(
    onDismiss: () -> Unit,
    onRate: () -> Unit,
    isSubmitting: Boolean = false,
    modifier: Modifier = Modifier
) {
    var selectedRating by remember { mutableIntStateOf(5) }
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current

    TempoModalSheet(
        onDismiss = onDismiss,
        modifier = modifier,
        containerColor = TempoSurfaceDialog,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            )
        },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Clean single-tile header badge
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(TempoShapes.radius16)
                    .background(GoldPrimary.copy(alpha = 0.08f))
                    .border(1.dp, GoldPrimary.copy(alpha = 0.18f), TempoShapes.radius16),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TempoIcons.StarFilled,
                    contentDescription = null,
                    tint = GoldPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.rate_enjoying),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.rate_message),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = TextSecondary,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Interactive 5-Star Rating Row
            FlowRow(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (starIndex in 1..5) {
                    val isFilled = starIndex <= selectedRating
                    val selected = starIndex == selectedRating
                    val targetColor = if (isFilled) GoldPrimary else TextQuaternary
                    val scale = if (reducedMotion) {
                        1f
                    } else {
                        animateFloatAsState(
                            targetValue = if (selected) 1.15f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "starScale$starIndex"
                        ).value
                    }
                    val starColor = if (reducedMotion) {
                        targetColor
                    } else {
                        animateColorAsState(targetColor, label = "starColor$starIndex").value
                    }

                    Box(
                        modifier = Modifier
                            .size(TempoSpacing.touchTarget)
                            .clip(TempoShapes.radius12)
                            .background(
                                if (isFilled) {
                                    GoldPrimary.copy(alpha = 0.06f)
                                } else {
                                    Color.White.copy(alpha = 0.02f)
                                }
                            )
                            .border(
                                0.5.dp,
                                if (isFilled) GoldPrimary.copy(alpha = 0.20f) else GlassBorderSoft,
                                TempoShapes.radius12
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectedRating = starIndex
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFilled) {
                                TempoIcons.StarFilled
                            } else {
                                TempoIcons.StarOutline
                            },
                            contentDescription = pluralStringResource(
                                R.plurals.home_rate_stars,
                                starIndex,
                                starIndex
                            ),
                            tint = starColor,
                            modifier = Modifier.size(22.dp).scale(scale)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Sentiment label based on star selection
            val sentimentText = when (selectedRating) {
                5 -> "5.0 ★ Exceptional music tracking"
                4 -> "4.0 ★ Great listening companion"
                3 -> "3.0 ★ Good experience"
                else -> "Help us craft a 5-star experience"
            }
            Text(
                text = sentimentText.uppercase(),
                style = KickerSmall,
                color = TextSecondary,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(20.dp))

            // Value Trust Badges
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrustBadge(text = "100% Ad-Free")
                TrustBadge(text = "Local-First")
                TrustBadge(text = "No Account")
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (isSubmitting) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = TempoPrimary,
                        strokeWidth = 2.dp
                    )
                }
            } else {
                TempoDialogPrimaryButton(
                    text = stringResource(R.string.rate_now),
                    onClick = onRate,
                    icon = TempoIcons.GooglePlay,
                    containerColor = TempoPrimary,
                    contentColor = TextOnAccent
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            TempoDialogSecondaryButton(
                text = stringResource(R.string.rate_not_now),
                onClick = onDismiss,
                enabled = !isSubmitting
            )
        }
    }
}

@Composable
private fun TrustBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(TempoShapes.radius8)
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.5.dp, GlassBorderSoft, TempoShapes.radius8)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Medium
        )
    }
}
