package me.avinas.tempo.ui.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.appearance.AppearancePaletteResolver
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.TempoDropdownMenu
import me.avinas.tempo.ui.components.TempoDropdownMenuItem
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.components.TempoMenuDivider
import me.avinas.tempo.ui.components.TempoMenuKicker
import me.avinas.tempo.ui.theme.GlassBorderSoft
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.theme.GoldenAmber
import me.avinas.tempo.ui.theme.LocalTempoPalette
import me.avinas.tempo.ui.theme.TempoCyan
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.util.displayRelativeTimestamp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryListItem(
    item: HistoryItem,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    // type, deleteFromHistory
    onMarkContent: ((String, Boolean) -> Unit)? = null,
    // type, deleteFromHistory - artist level
    onMarkArtist: ((String, Boolean) -> Unit)? = null
) {
    var showMenu by remember(item.id) { mutableStateOf(false) }
    val walkthroughController = me.avinas.tempo.ui.components.LocalWalkthroughController.current
    val haptics = LocalHapticFeedback.current

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .combinedClickable(
                    onClick = {
                        walkthroughController.dismiss()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                    onLongClick = {
                        walkthroughController.dismiss()
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    }
                ),
            shape = MaterialTheme.shapes.medium,
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center
                ) {
                    if (!me.avinas.tempo.ui.theme.LocalTempoAppearance.current.showHistoryArtwork ||
                        item.album_art_url.isNullOrBlank()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    .copy(alpha = 0.78f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    } else {
                        CachedAsyncImage(
                            imageUrl = item.album_art_url,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            targetSizeDp = 44
                        )
                    }

                    // Visual Badge for Non-Music Content on Art
                    if (item.content_type != "MUSIC") {
                        val badgeColor = when (item.content_type) {
                            "PODCAST" -> TempoCyan
                            "AUDIOBOOK" -> GoldenAmber
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(badgeColor)
                                .size(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (item.content_type == "PODCAST") {
                                    TempoIcons.Podcast
                                } else {
                                    TempoIcons.Audiobook
                                },
                                contentDescription = item.content_type,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        // Desktop source tag
                        if (item.source.startsWith("desktop:")) {
                            val palette = LocalTempoPalette.current
                            val desktopAccent = MaterialTheme.colorScheme.tertiary
                            val badgeColor = remember(palette, desktopAccent) {
                                AppearancePaletteResolver.readableAccent(
                                    palette,
                                    desktopAccent,
                                    palette.surfaceSunken
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .background(badgeColor.copy(alpha = 0.10f))
                                    .border(
                                        0.8.dp,
                                        badgeColor.copy(alpha = 0.35f),
                                        MaterialTheme.shapes.extraSmall
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.history_desktop_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val trackingLabel = when (item.trackingConfidence) {
                        "inferred" -> R.string.history_tracking_inferred
                        "estimated" -> R.string.history_tracking_recovered
                        else -> null
                    }
                    trackingLabel?.let {
                        Text(
                            text = stringResource(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = displayRelativeTimestamp(item.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        fontWeight = FontWeight.Medium
                    )

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDeleteClick()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = TempoIcons.Trash,
                            contentDescription = stringResource(R.string.history_delete_button),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Context Menu for Blocking Content
        TempoDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            TempoMenuKicker(text = stringResource(R.string.tracking_always_music))
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_always_music_track),
                leadingIcon = Icons.Rounded.MusicNote,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                onClick = {
                    onMarkContent?.invoke("ALWAYS_MUSIC", false)
                    showMenu = false
                }
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_always_music_artist, item.artist),
                leadingIcon = Icons.Rounded.MusicNote,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                enabled = !me.avinas.tempo.utils.ArtistParser.isUnknownArtist(item.artist),
                onClick = {
                    onMarkArtist?.invoke("ALWAYS_MUSIC", false)
                    showMenu = false
                }
            )

            TempoMenuDivider()

            TempoMenuKicker(text = stringResource(R.string.history_block_track))
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_its_a_podcast),
                subtitle = stringResource(R.string.history_remove_and_block),
                leadingIcon = TempoIcons.Podcast,
                leadingIconTint = TempoCyan,
                onClick = {
                    onMarkContent?.invoke("PODCAST", true)
                    showMenu = false
                }
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_its_an_audiobook),
                subtitle = stringResource(R.string.history_remove_and_block),
                leadingIcon = TempoIcons.Audiobook,
                leadingIconTint = GoldenAmber,
                onClick = {
                    onMarkContent?.invoke("AUDIOBOOK", true)
                    showMenu = false
                }
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_video_non_music_track),
                subtitle = stringResource(R.string.history_video_non_music_track_description),
                leadingIcon = Icons.Default.PlayCircle,
                leadingIconTint = TempoError,
                isDestructive = true,
                onClick = {
                    onMarkContent?.invoke("NON_MUSIC", true)
                    showMenu = false
                }
            )

            TempoMenuDivider()

            TempoMenuKicker(
                text = stringResource(R.string.history_block_entire_artist),
                color = TempoError.copy(alpha = 0.8f)
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_artist_is_podcast, item.artist),
                subtitle = stringResource(R.string.history_remove_all_from_source),
                leadingIcon = TempoIcons.Podcast,
                leadingIconTint = TempoError,
                isDestructive = true,
                onClick = {
                    onMarkArtist?.invoke("PODCAST", true)
                    showMenu = false
                }
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_artist_is_audiobook, item.artist),
                subtitle = stringResource(R.string.history_remove_all_from_source),
                leadingIcon = TempoIcons.Audiobook,
                leadingIconTint = TempoError,
                isDestructive = true,
                onClick = {
                    onMarkArtist?.invoke("AUDIOBOOK", true)
                    showMenu = false
                }
            )
            TempoDropdownMenuItem(
                title = stringResource(R.string.history_video_non_music_artist, item.artist),
                subtitle = stringResource(R.string.history_video_non_music_artist_description),
                leadingIcon = Icons.Default.Close,
                leadingIconTint = TempoError,
                isDestructive = true,
                onClick = {
                    onMarkArtist?.invoke("NON_MUSIC", true)
                    showMenu = false
                }
            )
        }
    }
}

@Composable
fun HistoryEmptyState() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp, horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.history_empty_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.history_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun SearchEmptyState(query: String, onClear: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp, horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(GlassFrostSoft)
                    .border(1.dp, GlassBorderSoft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.history_search_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.history_search_empty_message, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            TempoActionButton(
                label = stringResource(R.string.stats_search_clear),
                onClick = onClear,
                modifier = Modifier.heightIn(min = TempoSpacing.touchTarget),
                priority = TempoActionPriority.TERTIARY
            )
        }
    }
}
