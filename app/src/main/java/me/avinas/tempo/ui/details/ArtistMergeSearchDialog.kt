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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.TempoDialogButtonRow
import me.avinas.tempo.ui.components.TempoDialogShape
import me.avinas.tempo.ui.theme.*

/**
 * Dialog for searching and selecting an artist to merge into.
 */
@Composable
fun ArtistMergeSearchDialog(
    sourceArtistId: Long,
    sourceArtistName: String,
    onDismiss: () -> Unit,
    onMergeComplete: () -> Unit,
    viewModel: MergeArtistViewModel = hiltViewModel()
) {
    val appearancePalette = LocalTempoPalette.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isProcessing = uiState.mergeStatus is ArtistMergeStatus.Processing

    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelSearch() }
    }

    LaunchedEffect(sourceArtistId) {
        viewModel.setSourceArtistId(sourceArtistId)
    }

    LaunchedEffect(uiState.mergeStatus) {
        if (uiState.mergeStatus is ArtistMergeStatus.Success) {
            onMergeComplete()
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.details_merge_artist),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = appearancePalette.onSurface
                    )
                    Text(
                        text = stringResource(R.string.merge_merging, sourceArtistName),
                        style = MaterialTheme.typography.bodySmall,
                        color = appearancePalette.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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

            Text(
                text = stringResource(R.string.merge_artist_search),
                style = MaterialTheme.typography.bodySmall,
                color = appearancePalette.mutedText
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Search Input
            TempoSearchField(
                query = uiState.query,
                onQueryChange = viewModel::onQueryChange,
                label = stringResource(R.string.merge_artist_search_placeholder),
                clearLabel = stringResource(R.string.a11y_clear_artist_search),
                enabled = !isProcessing
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Content area
            when {
                isProcessing -> Spacer(modifier = Modifier.weight(1f))
                uiState.isSearching -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularLoadingIndicator(color = appearancePalette.accent, strokeWidth = 2.dp)
                    }
                }
                uiState.searchResults.isEmpty() && uiState.query.trim().length >= 2 -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(R.string.merge_artist_no_results), color = appearancePalette.mutedText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                uiState.searchResults.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.merge_search_artists),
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
                            key = { artist -> artist.id }
                        ) { artist ->
                            ArtistSearchItem(
                                artist = artist,
                                onClick = { viewModel.selectArtistForMerge(artist) }
                            )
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
                            R.string.merge_artist_into,
                            sourceArtistName,
                            uiState.pendingMergeTarget!!.name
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
            if (uiState.mergeStatus is ArtistMergeStatus.Error) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = (uiState.mergeStatus as ArtistMergeStatus.Error).message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Processing indicator
            if (uiState.mergeStatus is ArtistMergeStatus.Processing) {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TempoLinearLoadingIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = appearancePalette.accent
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.merge_merging_artists),
                        color = appearancePalette.mutedText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

/**
 * Individual artist item in search results.
 */
@Composable
private fun ArtistSearchItem(
    artist: Artist,
    onClick: () -> Unit
) {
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
        // Artist image or placeholder
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(GlassFrostMedium),
            contentAlignment = Alignment.Center
        ) {
            if (!artist.imageUrl.isNullOrBlank()) {
                CachedAsyncImage(
                    imageUrl = artist.imageUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    targetSizeDp = 44,
                    error = {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = appearancePalette.mutedText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                )
            } else {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    tint = appearancePalette.mutedText,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = appearancePalette.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (artist.genres.isNotEmpty()) {
                Text(
                    text = artist.genres.take(3).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = appearancePalette.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (artist.country != null) {
                Text(
                    text = artist.country,
                    style = MaterialTheme.typography.bodySmall,
                    color = appearancePalette.mutedText
                )
            }
        }

        // The entire row is the action; no redundant spoken arrow.
    }
}
