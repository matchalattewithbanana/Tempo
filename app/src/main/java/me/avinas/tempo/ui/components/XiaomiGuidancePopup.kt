package me.avinas.tempo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.visible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.ui.theme.TempoWarning
import me.avinas.tempo.ui.theme.rememberReducedMotion

@Composable
fun XiaomiGuidancePopup(onDismiss: () -> Unit, onConfigure: () -> Unit) {
    val reduceMotion = rememberReducedMotion()
    val fade = if (reduceMotion) {
        snap<Float>()
    } else {
        MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    }
    val scale = if (reduceMotion) {
        snap<Float>()
    } else {
        MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    }
    var visible by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) { visible = true }

    fun dismissAnimated(action: () -> Unit) {
        if (reduceMotion) {
            action()
            return
        }
        visible = false
        coroutineScope.launch {
            delay(200)
            action()
        }
    }

    Dialog(
        onDismissRequest = { dismissAnimated(onDismiss) },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = fade),
            exit = fadeOut(animationSpec = fade)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = visible,
                    enter = scaleIn(
                        initialScale = 0.92f,
                        animationSpec = scale
                    ) + fadeIn(animationSpec = fade),
                    exit = scaleOut(targetScale = 0.92f, animationSpec = scale) +
                        fadeOut(animationSpec = fade)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .padding(horizontal = 24.dp)
                    ) {
                        TempoDialogSurface {
                            Spacer(modifier = Modifier.height(8.dp))

                            TempoDialogIcon(
                                icon = Icons.Default.Warning,
                                tint = TempoWarning,
                                size = 56
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            TempoDialogTitle(
                                text = stringResource(R.string.xiaomi_guidance_title)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            TempoDialogBody(
                                text = stringResource(R.string.xiaomi_guidance_desc)
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            TempoDialogPrimaryButton(
                                text = stringResource(R.string.xiaomi_guidance_configure),
                                onClick = { dismissAnimated(onConfigure) },
                                icon = Icons.Default.Settings
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            TempoDialogSecondaryButton(
                                text = stringResource(R.string.xiaomi_guidance_later),
                                onClick = { dismissAnimated(onDismiss) }
                            )
                        }
                    }
                }
            }
        }
    }
}
