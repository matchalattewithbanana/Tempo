package me.avinas.tempo.ui.details

import me.avinas.tempo.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import me.avinas.tempo.ui.theme.*
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.ui.components.TempoDialogButtonRow
import me.avinas.tempo.ui.components.TempoDialogShape
import me.avinas.tempo.ui.components.CachedAsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import me.avinas.tempo.designsystem.TempoSearchField
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator

@Composable
fun MergeSearchDialog(
    sourceTrackId: Long,
    onDismiss: () -> Unit,
    onTrackSelected: (Track) -> Unit,
    viewModel: MergeTrackViewModel = hiltViewModel()
) {
    val appearancePalette = LocalTempoPalette.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isProcessing = uiState.mergeStatus is MergeStatus.Processing

    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelSearch() }
    }

    // Set source track ID once
    LaunchedEffect(sourceTrackId) {
        viewModel.setSourceTrackId(sourceTrackId)
    }

    // Handle merge completion
    LaunchedEffect(uiState.mergeStatus) {
        if (uiState.mergeStatus is MergeStatus.Success) {
            onDismiss()
        }
    }

    Dialog(onDismissRequest = { if (!isProcessing) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(TempoDialogShape.shape)
                .background(appearancePalette.elevatedSurface)
                .border(1.dp, appearancePalette.border.copy(alpha = 0.45f), TempoDialogShape.shape)
                .padding(20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.details_merge_with),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = appearancePalette.onSurface
                )
                IconButton(
                    onClick = onDismiss,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .size(TempoSpacing.touchTarget)
                        .clip(CircleShape)
                        .background(GlassFrostSoft)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.album_close_cd),
                        tint = appearancePalette.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Info text
            Text(
                text = stringResource(R.string.merge_track_search),
                style = MaterialTheme.typography.bodySmall,
                color = appearancePalette.mutedText
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Search Input
            TempoSearchField(
                query = uiState.query,
                onQueryChange = viewModel::onQueryChange,
                label = stringResource(R.string.merge_track_search_placeholder),
                clearLabel = stringResource(R.string.a11y_clear_track_search),
                enabled = !isProcessing
            )

            Spacer(modifier = Modifier.height(14.dp))

            when {
                isProcessing -> Spacer(modifier = Modifier.weight(1f))
                uiState.isSearching -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        TempoCircularLoadingIndicator(color = appearancePalette.accent, strokeWidth = 2.dp)
                    }
                }
                uiState.searchResults.isEmpty() && uiState.query.trim().length >= 2 -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.merge_track_no_results), color = appearancePalette.mutedText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                uiState.searchResults.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.merge_search_tracks),
                            color = appearancePalette.mutedText,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = uiState.searchResults,
                            key = { track -> track.id }
                        ) { track ->
                            TrackSearchItem(track = track, onClick = {
                                viewModel.selectTrackForMerge(track)
                            })
                        }
                    }
                }
            }

            // Confirmation panel for pending merge
            if (!isProcessing && uiState.pendingMergeTarget != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(appearancePalette.surfaceSunken)
                        .padding(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.merge_confirm),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = appearancePalette.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.merge_track_into,
                            uiState.pendingMergeTarget!!.title,
                            uiState.pendingMergeTarget!!.artist
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = appearancePalette.mutedText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.merge_cannot_undo),
                        style = MaterialTheme.typography.bodySmall,
                        color = appearancePalette.mutedText
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    TempoDialogButtonRow(
                        primaryText = stringResource(R.string.details_edit_title_merge_button),
                        onPrimary = { viewModel.confirmMerge() },
                        secondaryText = stringResource(R.string.common_cancel),
                        onSecondary = { viewModel.cancelMerge() },
                        primaryEnabled = !isProcessing,
                        secondaryEnabled = !isProcessing
                    )
                }
            }

            // Error message
            if (uiState.mergeStatus is MergeStatus.Error) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = (uiState.mergeStatus as MergeStatus.Error).message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (uiState.mergeStatus is MergeStatus.Processing) {
                Spacer(modifier = Modifier.height(14.dp))
                TempoLinearLoadingIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = appearancePalette.accent
                )
            }
        }
    }
}

@Composable
fun TrackSearchItem(track: Track, onClick: () -> Unit) {
    val appearancePalette = LocalTempoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(GlassFrostSoft)
            .heightIn(min = TempoSpacing.touchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Track artwork or placeholder
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.small)
                .background(GlassFrostMedium),
            contentAlignment = Alignment.Center
        ) {
            if (!track.albumArtUrl.isNullOrBlank()) {
                CachedAsyncImage(
                    imageUrl = track.albumArtUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    targetSizeDp = 40,
                    error = {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = appearancePalette.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = appearancePalette.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = appearancePalette.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = appearancePalette.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
