package me.avinas.tempo.ui.home.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.theme.CaptionSmall
import me.avinas.tempo.ui.theme.KickerSmall
import me.avinas.tempo.ui.theme.premiumClickable
import me.avinas.tempo.ui.util.observableLocale

/* QuickStatsRow — two figures, shared baseline */
@Composable
fun QuickStatsRow(
    topArtistName: String?,
    topArtistImage: String?,
    topTrackName: String?,
    topTrackImage: String?,
    topArtistPlayCount: Int? = null,
    topTrackArtist: String? = null,
    topTrackPlayCount: Int? = null,
    onArtistClick: (() -> Unit)? = null,
    onTrackClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TempoSpacing.medium),
        verticalAlignment = Alignment.Top
    ) {
        // Top Artist Editorial Card
        GlassCard(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onArtistClick != null && topArtistName != null) {
                        Modifier.premiumClickable(onClick = onArtistClick, pressedScale = 0.97f)
                    } else {
                        Modifier
                    }
                ),
            variant = GlassCardVariant.QuietGlass,
            shape = me.avinas.tempo.ui.components.appearanceCardShape(),
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            borderWidth = 0.8.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Kicker row
                Text(
                    text = stringResource(R.string.home_top_artist).uppercase(observableLocale()),
                    style = KickerSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(TempoSpacing.medium))

                // Circular Artist Avatar
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                ) {
                    CachedAsyncImage(
                        imageUrl = topArtistImage,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        placeholder = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = topArtistName ?: "—",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                val artistSubtitle = if (topArtistPlayCount != null && topArtistPlayCount > 0) {
                    pluralStringResource(
                        R.plurals.widget_play_count,
                        topArtistPlayCount,
                        topArtistPlayCount
                    )
                } else {
                    stringResource(R.string.details_rank_most_played)
                }

                Text(
                    text = artistSubtitle,
                    style = CaptionSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }

        // On Repeat Track Editorial Card
        GlassCard(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onTrackClick != null && topTrackName != null) {
                        Modifier.premiumClickable(onClick = onTrackClick, pressedScale = 0.97f)
                    } else {
                        Modifier
                    }
                ),
            variant = GlassCardVariant.QuietGlass,
            shape = me.avinas.tempo.ui.components.appearanceCardShape(),
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            borderWidth = 0.8.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Kicker row
                Text(
                    text = stringResource(R.string.home_on_repeat).uppercase(observableLocale()),
                    style = KickerSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(TempoSpacing.medium))

                // Rounded Track Art
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            MaterialTheme.shapes.medium
                        )
                ) {
                    CachedAsyncImage(
                        imageUrl = topTrackImage,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        placeholder = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = topTrackName ?: "—",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                val trackSubtitle = if (!topTrackArtist.isNullOrBlank()) {
                    topTrackArtist
                } else if (topTrackPlayCount != null && topTrackPlayCount > 0) {
                    pluralStringResource(
                        R.plurals.widget_play_count,
                        topTrackPlayCount,
                        topTrackPlayCount
                    )
                } else {
                    stringResource(R.string.home_on_repeat)
                }

                Text(
                    text = trackSubtitle,
                    style = CaptionSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
