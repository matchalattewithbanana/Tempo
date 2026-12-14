package me.avinas.tempo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.avinas.tempo.designsystem.TempoMotion
import me.avinas.tempo.ui.theme.rememberReducedMotion
import me.avinas.tempo.R
import me.avinas.tempo.ui.theme.TempoWarning

@Composable
fun XiaomiGuidancePopup(
    onDismiss: () -> Unit,
    onConfigure: () -> Unit
) {
    val reduceMotion = rememberReducedMotion()
    val effects = TempoMotion.effects<Float>()
    val spatial = TempoMotion.spatial<Float>()
    var visible by remember { mutableStateOf(false) }
    var actionDispatched by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { visible = true }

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
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = visible || reduceMotion,
                    enter = if (reduceMotion) {
                        EnterTransition.None
                    } else {
                        scaleIn(initialScale = 0.92f, animationSpec = spatial) +
                            fadeIn(animationSpec = effects)
                    },
                    exit = ExitTransition.None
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
                                onClick = { dispatchAction(onConfigure) },
                                icon = Icons.Default.Settings
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            TempoDialogSecondaryButton(
                                text = stringResource(R.string.xiaomi_guidance_later),
                                onClick = { dispatchAction(onDismiss) }
                            )
                        }
                    }
                }
            }
        }
    }
}
