@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.ui.components.DeepOceanBackground
import me.avinas.tempo.ui.theme.TempoDarkBackground
import me.avinas.tempo.ui.theme.TempoPrimary
import me.avinas.tempo.ui.theme.TextOnAccent
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.ui.utils.adaptiveSizeByCategory
import me.avinas.tempo.ui.utils.adaptiveTextUnitByCategory
import me.avinas.tempo.ui.utils.rememberScreenHeightPercentage
import me.avinas.tempo.ui.utils.scaledSize

/**
 * Welcome onboarding screen in three layers:
 *   back · native revolving notes around the head,
 *   mid  · welcome.png fullscreen art,
 *   top  · headline + CTA overlaid on the image.
 * Entry plays once as one foreground hero transition. Decorative artwork
 * remains stable, and reduced-motion settings skip the transition entirely.
 */
@Composable
fun WelcomeScreen(onGetStarted: () -> Unit, onSkip: () -> Unit) {
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current

    // One onboarding hero transition: content moves with the spatial spring
    // while opacity uses the effects spring. No hand-authored stagger or tween.
    val contentSpatial = remember { Animatable(0f) }
    val contentEffects = remember { Animatable(0f) }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            contentSpatial.snapTo(1f)
            contentEffects.snapTo(1f)
        } else {
            kotlinx.coroutines.coroutineScope {
                launch { contentSpatial.animateTo(1f, animationSpec = spatialSpec) }
                launch { contentEffects.animateTo(1f, animationSpec = effectsSpec) }
            }
        }
    }

    // Full-bleed: the art owns the whole screen, copy sits on top.
    DeepOceanBackground(
        modifier = Modifier.fillMaxSize()
    ) {
        // Backdrop remains stable; only the foreground content performs the
        // first-run hero transition.
        WelcomeBackdrop(modifier = Modifier.fillMaxSize())

        // Reserve space for Skip even when the headline wraps at larger font scales.
        val fadeHeight = 64.dp
        val scrim = Brush.verticalGradient(
            colors = listOf(Color.Transparent, TempoDarkBackground.copy(alpha = 0.8f)),
            endY = with(LocalDensity.current) { fadeHeight.toPx() }
        )
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSkip()
                },
                modifier =
                Modifier
                    .align(Alignment.End)
                    .statusBarsPadding()
                    .padding(adaptiveSizeByCategory(16.dp, 14.dp, 12.dp)),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = TempoDarkBackground.copy(alpha = 0.8f),
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(R.string.welcome_skip),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            // The gradient reaches full strength before the first line of copy.
            Column(
                modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .background(scrim)
                    .padding(top = fadeHeight)
                    .navigationBarsPadding()
                    .padding(horizontal = adaptiveSizeByCategory(24.dp, 22.dp, 20.dp))
                    .padding(bottom = rememberScreenHeightPercentage(0.03f)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val headlineSize = adaptiveTextUnitByCategory(32.sp, 29.sp, 26.sp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = contentEffects.value
                        translationY = (1f - contentSpatial.value) * 18f
                    }
                ) {
                    Text(
                        text = stringResource(R.string.welcome_headline_1),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = headlineSize,
                        textAlign = TextAlign.Center,
                        lineHeight = adaptiveTextUnitByCategory(38.sp, 35.sp, 32.sp)
                    )
                    Text(
                        text = stringResource(R.string.welcome_headline_2),
                        style =
                        MaterialTheme.typography.headlineMedium.copy(
                            brush = Brush.linearGradient(listOf(Color.White, TempoPrimary))
                        ),
                        fontWeight = FontWeight.Bold,
                        fontSize = headlineSize,
                        textAlign = TextAlign.Center,
                        lineHeight = adaptiveTextUnitByCategory(38.sp, 35.sp, 32.sp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onGetStarted()
                    },
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = contentEffects.value
                            translationY = (1f - contentSpatial.value) * 18f
                        }
                        .heightIn(min = scaledSize(54.dp, 0.85f, 1.1f)),
                    colors =
                    ButtonDefaults.buttonColors(
                        containerColor = TempoPrimary,
                        contentColor = TextOnAccent
                    ),
                    shape = MaterialTheme.shapes.extraLarge
                ) {
                    Text(
                        text = stringResource(R.string.welcome_get_started),
                        fontSize = adaptiveTextUnitByCategory(18.sp, 17.sp, 16.sp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
