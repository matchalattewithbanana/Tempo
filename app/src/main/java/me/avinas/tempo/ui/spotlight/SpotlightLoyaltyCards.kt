@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.spotlight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoTypography
import me.avinas.tempo.ui.components.GlassCard

@Composable
fun DashboardArtistLoyaltyCard(
    data: SpotlightCardData.ArtistLoyalty,
    showShareButton: Boolean = true,
    modifier: Modifier = Modifier,
    onShareClick: () -> Unit = {}
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        backgroundColor = Color(0xFF1E1E1E),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
        ) {
            // 1. Warm "Listening Room" Background
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        // Dark Amber/Wood tone
                        colors = listOf(Color(0xFF2C1E18), Color(0xFF0F0A08))
                    )
                )
                // "Dust" particles
                val random = Random(123)
                for (i in 0..50) {
                    drawCircle(
                        color = Color(0xFFFCD34D).copy(alpha = 0.1f),
                        radius = random.nextFloat() * 2.dp.toPx(),
                        center = Offset(
                            random.nextFloat() * size.width,
                            random.nextFloat() * size.height
                        )
                    )
                }
            }

            // 2. Vinyl Stack Visualization
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, bottom = 24.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                // Stack of records
                // We draw multiple "spines" of records
                val stackCount = (data.uniqueTrackCount / 2).coerceIn(3, 15)

                Column(verticalArrangement = Arrangement.spacedBy((-12).dp)) {
                    repeat(stackCount) { index ->
                        val isTop = index == stackCount - 1
                        val width = 180.dp + (index * 2).dp // Slight variation
                        val color = if (isTop) {
                            Color(0xFF1DB954)
                        } else {
                            Color.White.copy(alpha = 0.1f + (index * 0.05f))
                        }

                        Box(
                            modifier = Modifier
                                .width(width)
                                .height(24.dp)
                                // Rotated slightly for chaotic stack look
                                .rotate(if (index % 2 == 0) -1f else 1f)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    brush = Brush.horizontalGradient(
                                        0.0f to Color(0xFF121212),
                                        0.1f to color.copy(alpha = 0.5f), // Spine highlight
                                        0.9f to Color(0xFF121212)
                                    )
                                )
                                .border(
                                    0.5.dp,
                                    Color.White.copy(alpha = 0.2f),
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }
            }

            // 3. Info Content (Right Side)
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(180.dp)
                    .padding(top = 24.dp, end = 20.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.End
            ) {
                DashboardHeader(
                    title = stringResource(R.string.spotlight_deep_cut),
                    icon = Icons.Filled.Album,
                    iconColor = Color(0xFFF59E0B), // Amber 500
                    showShareButton = showShareButton,
                    onShareClick = onShareClick
                )

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    text = stringResource(R.string.metric_integer, data.uniqueTrackCount),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF59E0B)
                )
                Text(
                    text = stringResource(R.string.spotlight_unique_tracks).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFCD34D).copy(alpha = 0.7f),
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.spotlight_entire_catalog, data.artistName),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.End,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// 9. Discovery -> "The Sonic Horizon" (Event Horizon)
@Composable
fun DashboardDiscoveryCard(
    data: SpotlightCardData.Discovery,
    showShareButton: Boolean = true,
    modifier: Modifier = Modifier,
    onShareClick: () -> Unit = {}
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        backgroundColor = Color.Black,
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
        ) {
            // 1. Event Horizon Visualization
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width * 0.5f
                val centerY = size.height * 0.6f
                val maxRadius = size.width * 0.8f

                // Core accent mapped to discovery type
                val coreColor = when (data.discoveryType) {
                    "The Explorer" -> Color(0xFF8B5CF6) // Violet (New)
                    "The Time Traveler" -> Color(0xFFF59E0B) // Amber (Old/Gold)
                    else -> Color(0xFF06B6D4) // Cyan (Balanced)
                }

                // A. Accretion Disk (Swirling gradients)
                withTransform({
                    translate(centerX, centerY)
                    scale(1f, 0.4f) // Flatten perspective
                    rotate(degrees = 20f, pivot = Offset.Zero) // Tilt
                }) {
                    // Outer Glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(coreColor.copy(alpha = 0.6f), Color.Transparent),
                            radius = maxRadius
                        ),
                        radius = maxRadius
                    )

                    // The Ring System (Representation of Repeats vs New)
                    val ringWidth = 40.dp.toPx()
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                coreColor,
                                Color.White,
                                coreColor.copy(alpha = 0.5f),
                                coreColor
                            )
                        ),
                        radius = maxRadius * 0.6f,
                        style = Stroke(width = ringWidth)
                    )

                    // Gaps/Debris in ring based on Variety score
                    if (data.varietyScore > 50) {
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.3f),
                            radius = maxRadius * 0.6f,
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 20f), 0f)
                            )
                        )
                    }
                }

                // B. The Singularity (Black Hole Center) - Pure Black
                drawCircle(
                    color = Color.Black,
                    radius = maxRadius * 0.25f,
                    center = Offset(centerX, centerY)
                )

                // C. Photon Ring (Thin bright border around black hole)
                drawCircle(
                    color = Color.White.copy(alpha = 0.8f),
                    radius = maxRadius * 0.255f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // 2. Info Overlay
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                DashboardHeader(
                    title = stringResource(R.string.spotlight_horizon),
                    icon = Icons.Filled.AllInclusive, // Infinity symbol
                    iconColor = Color.White,
                    showShareButton = showShareButton,
                    onShareClick = onShareClick
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = stringResource(
                                R.string.metric_percent,
                                data.newContentPercentage
                            ),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(R.string.spotlight_new_discoveries_2).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            letterSpacing = 1.sp
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = data.discoveryType.uppercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = when (data.discoveryType) {
                                "The Explorer" -> Color(0xFFA78BFA)
                                "The Time Traveler" -> Color(0xFFFBD38D)
                                else -> Color(0xFF67E8F9)
                            }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (data.topNewArtist != null) {
                                "Top find: ${data.topNewArtist}"
                            } else {
                                "Expanding horizons"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = TempoTypography.labelTiny.fontSize
                        )
                    }
                }
            }
        }
    }
}
