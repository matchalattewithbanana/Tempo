package me.avinas.tempo.ui.spotlight.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key as keyboardKey
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.backgroundColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.shape
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.AccentColors
import me.avinas.tempo.designsystem.TempoSpacing

/**
 * A draggable, editable text element on the canvas.
 */
@Composable
fun CanvasText(
    item: CanvasTextItem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onTransform: (offsetX: Float, offsetY: Float, scale: Float, rotation: Float) -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val moveLeftLabel = stringResource(R.string.tempo_move_left)
    val moveRightLabel = stringResource(R.string.tempo_move_right)
    val moveUpLabel = stringResource(R.string.appearance_move_up)
    val moveDownLabel = stringResource(R.string.tempo_move_down)
    val rotateLabel = stringResource(R.string.tempo_rotate)
    val enlargeLabel = stringResource(R.string.tempo_enlarge)
    val shrinkLabel = stringResource(R.string.tempo_shrink)
    val editTextLabel = stringResource(R.string.tempo_edit_text)
    val removeLabel = stringResource(R.string.common_remove)
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    val hapticFeedback = LocalHapticFeedback.current

    // Track if user is actively interacting
    var isTransforming by remember { mutableStateOf(false) }

    // Local transform state
    var offsetX by remember(item.id) { mutableFloatStateOf(item.offsetX) }
    var offsetY by remember(item.id) { mutableFloatStateOf(item.offsetY) }
    var scale by remember(item.id) { mutableFloatStateOf(item.scale) }
    var rotation by remember(item.id) { mutableFloatStateOf(item.rotation) }

    // Sync with external state only when NOT transforming
    LaunchedEffect(item.offsetX, item.offsetY, item.scale, item.rotation) {
        if (!isTransforming) {
            offsetX = item.offsetX
            offsetY = item.offsetY
            scale = item.scale
            rotation = item.rotation
        }
    }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
            }
            // Transform gestures
            .semantics {
                selected = isSelected
                onClick {
                    onSelect()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(moveLeftLabel) {
                        onTransform(offsetX - step, offsetY, scale, rotation)
                        true
                    },
                    CustomAccessibilityAction(moveRightLabel) {
                        onTransform(offsetX + step, offsetY, scale, rotation)
                        true
                    },
                    CustomAccessibilityAction(moveUpLabel) {
                        onTransform(offsetX, offsetY - step, scale, rotation)
                        true
                    },
                    CustomAccessibilityAction(moveDownLabel) {
                        onTransform(offsetX, offsetY + step, scale, rotation)
                        true
                    },
                    CustomAccessibilityAction(rotateLabel) {
                        onTransform(
                            offsetX,
                            offsetY,
                            scale,
                            rotation + 15f
                        )
                        true
                    },
                    CustomAccessibilityAction(enlargeLabel) {
                        onTransform(
                            offsetX,
                            offsetY,
                            (
                                scale +
                                    0.1f
                                ).coerceAtMost(3f),
                            rotation
                        )
                        true
                    },
                    CustomAccessibilityAction(shrinkLabel) {
                        onTransform(
                            offsetX,
                            offsetY,
                            (
                                scale -
                                    0.1f
                                ).coerceAtLeast(0.5f),
                            rotation
                        )
                        true
                    },
                    CustomAccessibilityAction(editTextLabel) {
                        onEdit()
                        true
                    },
                    CustomAccessibilityAction(removeLabel) {
                        onDelete()
                        true
                    }
                )
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.keyboardKey) {
                    Key.DirectionLeft -> onTransform(offsetX - step, offsetY, scale, rotation)
                    Key.DirectionRight -> onTransform(offsetX + step, offsetY, scale, rotation)
                    Key.DirectionUp -> onTransform(offsetX, offsetY - step, scale, rotation)
                    Key.DirectionDown -> onTransform(offsetX, offsetY + step, scale, rotation)
                    Key.R -> onTransform(offsetX, offsetY, scale, rotation + 15f)
                    Key.Delete -> onDelete()
                    Key.Enter -> onEdit()
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
            .pointerInput(item.id) {
                detectTransformGesturesWithCallbacks(
                    onGestureStart = {
                        isTransforming = true
                        onSelect()
                    },
                    onGestureEnd = {
                        isTransforming = false
                    },
                    onGesture = { _, panDelta, zoomDelta, rotationDelta ->
                        offsetX += panDelta.x
                        offsetY += panDelta.y
                        scale = (scale * zoomDelta).coerceIn(0.5f, 3f)
                        rotation += rotationDelta
                        onTransform(offsetX, offsetY, scale, rotation)
                    }
                )
            }
            // Tap gestures
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onSelect() },
                    onDoubleTap = { onEdit() },
                    onLongPress = {
                        onSelect()
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                )
            }
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 2.dp,
                        color = AccentColors.Sky,
                        shape = RoundedCornerShape(8.dp)
                    )
                } else {
                    Modifier
                }
            )
            .padding(if (isSelected) 4.dp else 0.dp)
    ) {
        // Text with styling
        val style = item.style
        val textStyle = TextStyle(
            fontFamily = style.fontPreset.fontFamily,
            fontSize = style.fontSize.sp,
            fontWeight = style.fontWeight,
            fontStyle = style.fontStyle,
            color = style.color,
            textAlign = style.alignment,
            shadow = if (style.hasShadow) {
                Shadow(
                    color = Color.Black.copy(alpha = 0.5f),
                    offset = Offset(2f, 2f),
                    blurRadius = 4f
                )
            } else {
                null
            }
        )

        Box(
            modifier = Modifier
                .then(
                    if (style.hasBackground) {
                        Modifier
                            .background(
                                style.backgroundColor,
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (style.hasOutline) {
                // Draw outline by rendering text multiple times with offset
                Box {
                    // Outline layer
                    Text(
                        text = item.text,
                        style = textStyle.copy(color = style.outlineColor),
                        modifier = Modifier.offset(1.dp, 0.dp)
                    )
                    Text(
                        text = item.text,
                        style = textStyle.copy(color = style.outlineColor),
                        modifier = Modifier.offset((-1).dp, 0.dp)
                    )
                    Text(
                        text = item.text,
                        style = textStyle.copy(color = style.outlineColor),
                        modifier = Modifier.offset(0.dp, 1.dp)
                    )
                    Text(
                        text = item.text,
                        style = textStyle.copy(color = style.outlineColor),
                        modifier = Modifier.offset(0.dp, (-1).dp)
                    )
                    // Main text on top
                    Text(
                        text = item.text,
                        style = textStyle
                    )
                }
            } else {
                Text(
                    text = item.text,
                    style = textStyle
                )
            }
        }

        // Control buttons (only when selected)
        if (isSelected) {
            // Keep the handle out of text measurement and cancel the canvas zoom.
            val radius = TempoSpacing.touchTarget / 2
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentSize(Alignment.TopEnd, unbounded = true)
                    .offset(x = radius, y = -radius)
                    .size(TempoSpacing.touchTarget)
                    .graphicsLayer {
                        val inverseZoom = 1f / scale.coerceIn(0.5f, 3f)
                        scaleX = inverseZoom
                        scaleY = inverseZoom
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = removeLabel,
                    tint = Color.White,
                    modifier = Modifier
                        .size(28.dp)
                        .background(AccentColors.Coral, CircleShape)
                        .padding(6.dp)
                )
            }
        }
    }
}
