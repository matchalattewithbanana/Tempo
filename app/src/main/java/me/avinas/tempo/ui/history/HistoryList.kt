package me.avinas.tempo.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.service.TrackingServiceHeartbeat
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.LoadErrorNotice
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.state.LoadIssue
import me.avinas.tempo.ui.state.UiState
import me.avinas.tempo.ui.state.resolveUiState
import me.avinas.tempo.ui.state.screenStateItems

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToDeleteHistoryItem(
    item: HistoryItem,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    onMarkContent: ((Long, String, Boolean) -> Unit)? = null,
    onMarkArtist: ((Long, String, Boolean) -> Unit)? = null
) {
    // Use item.id as key for all state to prevent state reuse when items shift
    var showDeleteDialog by remember(item.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // Reset dismiss state when item.id changes (item was deleted and a new one appeared)
    val dismissState = key(item.id) {
        rememberSwipeToDismissBoxState()
    }

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            showDeleteDialog = true
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        TempoConfirmationDialog(
            title = stringResource(R.string.history_delete_dialog_title),
            message = stringResource(R.string.history_delete_dialog_message, item.title),
            confirmLabel = stringResource(R.string.history_delete_button),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                showDeleteDialog = false
                scope.launch { dismissState.snapTo(SwipeToDismissBoxValue.Settled) }
                onDelete()
            },
            onDismiss = {
                showDeleteDialog = false
                scope.launch { dismissState.snapTo(SwipeToDismissBoxValue.Settled) }
            },
            destructive = true
        )
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val isDismissing = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart ||
                dismissState.currentValue == SwipeToDismissBoxValue.EndToStart

            if (isDismissing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.errorContainer,
                                    MaterialTheme.colorScheme.error
                                )
                            )
                        ),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(
                        imageVector = TempoIcons.Trash,
                        contentDescription = stringResource(R.string.history_delete_button),
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .padding(end = 24.dp)
                            .size(22.dp)
                    )
                }
            }
        },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true
    ) {
        HistoryListItem(
            item = item,
            onClick = onClick,
            onDeleteClick = { showDeleteDialog = true },
            onMarkContent = { type, delete -> onMarkContent?.invoke(item.track_id, type, delete) },
            onMarkArtist = { type, delete -> onMarkArtist?.invoke(item.track_id, type, delete) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryListContent(
    // Recent Activity section (live tracking, source != fm.last.import)
    groupedItems: Map<String, List<HistoryItem>>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    loadFailed: Boolean,
    pageFailed: Boolean,
    lastFmFailed: Boolean,
    onRetryLoad: () -> Unit,
    listState: LazyListState,
    viewModel: HistoryViewModel,
    onDeleteEvent: (Long) -> Unit,
    onNavigateToTrack: (Long) -> Unit,
    // View mode and archive data
    viewMode: HistoryViewMode = HistoryViewMode.UNIFIED,
    hasArchiveData: Boolean = false,
    archiveItems: List<ArchiveHistoryItem> = emptyList(),
    isLoadingArchive: Boolean = false,
    hasMoreArchive: Boolean = false,
    archiveLoadFailed: Boolean = false,
    archiveTrackCount: Int = 0,
    archiveTotalPlays: Long = 0,
    // Last.fm History section (source == fm.last.import)
    lastFmGroupedItems: Map<String, List<HistoryItem>> = emptyMap(),
    isLoadingMoreLastFm: Boolean = false,
    hasMoreLastFm: Boolean = false,
    onLoadMoreLastFm: () -> Unit = {},
    onViewModeChange: (HistoryViewMode) -> Unit = {},
    searchQuery: String = "",
    onClearSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val gaps by remember(context) {
        TrackingServiceHeartbeat.observeGaps(context.applicationContext)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    // NOTE: no manual scroll-to-item clamp here. The previous workaround
    // computed its own item count and issued requestScrollToItem() mid-fling,
    // fighting the fling's remeasure and triggering the subcompose
    // IllegalArgumentException it was meant to prevent. With stable item keys
    // Lazy clamps an out-of-range index internally; filter/search resets
    // recreate listState (see HistoryScreen remember keys) so the index is 0.

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = 16.dp + me.avinas.tempo.ui.navigation.LocalFloatingNavigationInset.current
            ),
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 960.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (gaps.isNotEmpty() && searchQuery.isBlank()) {
                item(key = "tracking_gaps") { TrackingGaps(gaps) }
            }
            // View Mode Toggle Banner (only show if user has archive data in SEPARATED mode)
            if (hasArchiveData && viewMode == HistoryViewMode.SEPARATED) {
                item(key = "view_mode_banner") {
                    SeparatedModeInfoBanner(
                        archiveTrackCount = archiveTrackCount,
                        archiveTotalPlays = archiveTotalPlays
                    )
                }
            }

            val hasRows = groupedItems.isNotEmpty() ||
                lastFmGroupedItems.isNotEmpty() || archiveItems.isNotEmpty()
            val state = resolveUiState(
                snapshot = Unit.takeIf { hasRows },
                loading = isLoading,
                failed = loadFailed,
                failure = LoadIssue.HISTORY
            )
            // Secondary sources render their own progress and retry rows below.
            val secondaryStatus = lastFmFailed || isLoadingMoreLastFm ||
                isLoadingArchive || archiveLoadFailed
            if (state != UiState.Empty || !secondaryStatus) {
                screenStateItems(
                    state = state,
                    loadingKey = "history_skeleton",
                    errorKey = "history_load_error",
                    emptyKey = "empty_state",
                    retry = onRetryLoad,
                    skeleton = { me.avinas.tempo.ui.components.TempoHistoryLoadingSkeleton() },
                    empty = {
                        if (searchQuery.isNotBlank()) {
                            SearchEmptyState(query = searchQuery, onClear = onClearSearch)
                        } else {
                            HistoryEmptyState()
                        }
                    }
                )
            }

            // SECTION 1: Recent Activity (Live Tracking)
            // In SEPARATED mode, show section header
            if (viewMode == HistoryViewMode.SEPARATED && groupedItems.isNotEmpty()) {
                item(key = "recent_activity_header") {
                    SectionDividerHeader(
                        title = stringResource(R.string.history_recent_activity),
                        subtitle = stringResource(R.string.history_recent_activity_subtitle),
                        icon = Icons.Default.PlayCircle,
                        iconTint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            groupedItems.forEach { (header, itemsList) ->
                stickyHeader(key = HistoryListKeys.header(header)) {
                    HistorySectionHeader(header)
                }
                items(
                    items = itemsList,
                    key = { HistoryListKeys.event(it.id) },
                    contentType = { "history_item" }
                ) { item ->
                    SwipeToDeleteHistoryItem(
                        item = item,
                        onDelete = { onDeleteEvent(item.id) },
                        onClick = { onNavigateToTrack(item.track_id) },
                        onMarkContent = viewModel::markContent,
                        onMarkArtist = viewModel::markArtistContent
                    )
                }
            }

            // Loading more indicator for Recent Activity
            if (isLoadingMore) {
                item(key = "loading_more_recent") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularLoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            }

            if (!isLoading && pageFailed) {
                item(key = "history_page_error") {
                    me.avinas.tempo.ui.components.LoadErrorNotice(
                        stringResource(R.string.history_page_failed),
                        viewModel::retryNextPage
                    )
                }
            }

            // SECTION 2: Last.fm History (only in SEPARATED mode)
            if (viewMode == HistoryViewMode.SEPARATED &&
                (
                    lastFmGroupedItems.isNotEmpty() || archiveItems.isNotEmpty() ||
                        lastFmFailed || isLoadingMoreLastFm
                    )
            ) {
                // Section header for Last.fm History
                item(key = "lastfm_history_header") {
                    SectionDividerHeader(
                        title = stringResource(R.string.history_lastfm_history),
                        subtitle = stringResource(R.string.history_lastfm_subtitle),
                        icon = Icons.Default.History,
                        iconTint = MaterialTheme.colorScheme.secondary
                    )
                }

                // Last.fm imported events from listening_events table
                lastFmGroupedItems.forEach { (header, itemsList) ->
                    stickyHeader(key = HistoryListKeys.header(header, importedSection = true)) {
                        HistorySectionHeader(header, isLastFmSection = true)
                    }
                    items(
                        items = itemsList,
                        key = { HistoryListKeys.event(it.id, importedSection = true) },
                        contentType = { "history_item" }
                    ) { item ->
                        SwipeToDeleteHistoryItem(
                            item = item,
                            onDelete = { onDeleteEvent(item.id) },
                            onClick = { onNavigateToTrack(item.track_id) },
                            onMarkContent = viewModel::markContent,
                            onMarkArtist = viewModel::markArtistContent
                        )
                    }
                }

                // Loading more indicator for Last.fm section
                if (isLoadingMoreLastFm) {
                    item(key = "loading_more_lastfm") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TempoCircularLoadingIndicator(
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                }

                if (!isLoading && lastFmFailed) {
                    item(key = "lastfm_load_error") {
                        me.avinas.tempo.ui.components.LoadErrorNotice(
                            stringResource(R.string.history_lastfm_load_failed),
                            viewModel::retryLastFm
                        )
                    }
                } else if (!isLoading && !isLoadingMoreLastFm && !loadFailed &&
                    hasMoreLastFm && lastFmGroupedItems.isNotEmpty()
                ) {
                    item(key = "lastfm_load_more") {
                        TextButton(onClick = onLoadMoreLastFm, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.history_load_more))
                        }
                    }
                }

                // Archive items (long-tail tracks)
                if (archiveItems.isNotEmpty()) {
                    item(key = "archive_sub_header") {
                        ArchiveSectionHeader(
                            itemCount = archiveItems.size,
                            totalTracks = archiveTrackCount
                        )
                    }

                    items(
                        items = archiveItems,
                        key = { HistoryListKeys.archive(it.archiveId) },
                        contentType = { "archive_item" }
                    ) { archiveItem ->
                        ArchiveHistoryListItem(item = archiveItem)
                    }
                }
            }

            // UNIFIED MODE: Archive section at bottom
            if (viewMode == HistoryViewMode.UNIFIED && archiveItems.isNotEmpty()) {
                item(key = "archive_header") {
                    ArchiveSectionHeader(
                        itemCount = archiveItems.size,
                        totalTracks = archiveTrackCount
                    )
                }

                items(
                    items = archiveItems,
                    key = { HistoryListKeys.archive(it.archiveId) },
                    contentType = { "archive_item" }
                ) { archiveItem ->
                    ArchiveHistoryListItem(item = archiveItem)
                }
            }

            if (isLoadingArchive) {
                item(key = "archive_loading") {
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularLoadingIndicator(
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            } else if (archiveLoadFailed) {
                item(key = "archive_error") {
                    LoadErrorNotice(
                        stringResource(R.string.history_archive_load_failed),
                        viewModel::loadMoreArchiveHistory
                    )
                }
            } else if (hasMoreArchive) {
                item(key = "archive_load_more") {
                    TextButton(
                        onClick = viewModel::loadMoreArchiveHistory,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.history_load_more_archive))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingGaps(gaps: List<TrackingServiceHeartbeat.Gap>) {
    val context = LocalContext.current
    val date = DateFormat.getDateFormat(context)
    val time = DateFormat.getTimeFormat(context)
    val resources = LocalResources.current
    fun stamp(ms: Long): String = resources.getString(
        R.string.settings_health_gap_datetime,
        date.format(Date(ms)),
        time.format(Date(ms))
    )
    var expanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.history_listener_gap),
                style = MaterialTheme.typography.titleSmall
            )
            for (gap in if (expanded) gaps else gaps.take(1)) {
                Text(
                    text = if (gap.end == null) {
                        stringResource(R.string.settings_health_gap_active, stamp(gap.start))
                    } else {
                        stringResource(
                            R.string.settings_health_gap_closed,
                            stamp(gap.start),
                            stamp(gap.end)
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (gaps.size > 1) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        stringResource(
                            if (expanded) R.string.history_hide_gaps else R.string.history_more_gaps
                        )
                    )
                }
            }
        }
    }
}

/**
 * Info banner shown in SEPARATED mode to explain the two-section layout.
 */
@Composable
fun SeparatedModeInfoBanner(
    archiveTrackCount: Int,
    archiveTotalPlays: Long,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = scheme.onSecondaryContainer.copy(alpha = 0.10f),
                contentColor = scheme.onSecondaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.history_lastfm_imported),
                    style = MaterialTheme.typography.titleSmallEmphasized
                )
                Text(
                    text = stringResource(
                        R.string.history_archive_summary,
                        archiveTotalPlays.formatNumber(),
                        archiveTrackCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSecondaryContainer
                )
            }
        }
    }
}

/**
 * Section divider header for Recent Activity / Last.fm History sections.
 */
@Composable
fun SectionDividerHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerHigh,
                contentColor = iconTint
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = scheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(color = scheme.outlineVariant)
    }
}

/**
 * Header for the archive section in history.
 */
@Composable
fun ArchiveSectionHeader(itemCount: Int, totalTracks: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = MaterialTheme.shapes.medium,
            color = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.history_from_archive),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.history_archive_showing, itemCount, totalTracks),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Display item for archived scrobbles.
 * Visually distinct with gold telemetry accents.
 */
@Composable
fun ArchiveHistoryListItem(item: ArchiveHistoryItem) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CachedAsyncImage(
                imageUrl = item.albumArtUrl.takeIf {
                    me.avinas.tempo.ui.theme.LocalTempoAppearance.current.showHistoryArtwork
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(MaterialTheme.shapes.medium),
                targetSizeDp = 52,
                placeholder = {
                    Surface(
                        modifier = Modifier.size(52.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = scheme.surfaceContainerHighest,
                        contentColor = scheme.onSurfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.trackTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.artistName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = MaterialTheme.shapes.small,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.widget_play_count,
                        item.playCount,
                        item.playCount
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/**
 * Format large numbers with K/M suffixes.
 */
private fun Long.formatNumber(): String = when {
    this >= 1_000_000 -> String.format(Locale.US, "%.1fM", this / 1_000_000.0)
    this >= 1_000 -> String.format(Locale.US, "%.1fK", this / 1_000.0)
    else -> this.toString()
}

@Composable
fun HistorySectionHeader(title: String, isLastFmSection: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surface,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.size(width = 4.dp, height = 18.dp),
                shape = CircleShape,
                color = if (isLastFmSection) scheme.secondary else scheme.primary,
                content = {}
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
