@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.rows
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoModalSheet
import me.avinas.tempo.ui.components.LocalWalkthroughController
import me.avinas.tempo.ui.components.ShareSnapshot
import me.avinas.tempo.ui.components.SnapshotShareDialog
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoSnackbar
import me.avinas.tempo.ui.components.WalkthroughStep

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = hiltViewModel(),
    onNavigateToTrack: (Long) -> Unit,
    scrollToTop: Boolean = false,
    onScrollToTopHandled: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.observeWhileVisible()
        }
    }
    var shareHistory by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    if (shareHistory.isNotEmpty()) {
        SnapshotShareDialog(
            snapshot = ShareSnapshot(
                title = stringResource(R.string.share_history_title),
                rows = shareHistory
            ),
            onDismiss = { shareHistory = emptyList() }
        )
    }
    // New search = new list: reset scroll synchronously via state recreation
    // (parent remember includes searchQuery). No manual scroll-to-item here:
    // issuing a scroll request mid-fling fights the fling's own remeasure and
    // was itself a trigger for the subcompose IllegalArgumentException.
    val listState =
        remember(uiState.viewMode, uiState.rangeDays, uiState.showSkips, uiState.searchQuery) {
            LazyListState()
        }
    LaunchedEffect(scrollToTop, listState) {
        if (scrollToTop) {
            listState.scrollToItem(0)
            onScrollToTopHandled()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    val pendingDeletes = remember { mutableStateListOf<Long>() }
    val deleteQueued = stringResource(R.string.history_delete_queued)
    val undoDelete = stringResource(R.string.history_delete_undo)

    fun queueDelete(id: Long) {
        if (id in pendingDeletes) return
        pendingDeletes.add(id)
        scope.launch {
            try {
                val result = snackbarHostState.showSnackbar(
                    message = deleteQueued,
                    actionLabel = undoDelete,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.Dismissed) viewModel.deleteListeningEvent(id)
            } finally {
                pendingDeletes.remove(id)
            }
        }
    }

    // Show feedback snackbar when message is set
    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
            viewModel.clearFeedbackMessage()
        }
    }

    val mutationError = uiState.mutationError?.let { stringResource(it) }
    LaunchedEffect(mutationError) {
        if (mutationError != null) {
            snackbarHostState.showSnackbar(mutationError, duration = SnackbarDuration.Short)
            viewModel.clearMutationError()
        }
    }

    // Pagination — prefetch 4 items before end to prevent scrolling stalls and avoid per-pixel offset recalculation
    val isAtBottom by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            if (layoutInfo.totalItemsCount == 0) {
                false
            } else {
                val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisibleIndex >= layoutInfo.totalItemsCount - 4
            }
        }
    }

    val walkthrough = LocalWalkthroughController.current
    val walkthroughStep by walkthrough.currentStep.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.showCoachMark) {
        if (uiState.showCoachMark) walkthrough.checkAndTrigger(WalkthroughStep.HISTORY_FILTER)
    }

    val sheetState = rememberModalBottomSheetState()
    var showFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(listState, isAtBottom, uiState.isLoading, uiState.isRefreshing, uiState.page) {
        if (isAtBottom) {
            viewModel.loadMore()
        }
    }

    if (showFilterSheet) {
        TempoModalSheet(
            onDismiss = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            HistoryFilterSheetContent(
                currentShowSkips = uiState.showSkips,
                currentDays = uiState.rangeDays,
                currentIncludeInferredTracking = uiState.includeInferredTracking,
                onApply = { days, skips, includeInferredTracking ->
                    viewModel.onFilterChanged(days, skips, includeInferredTracking)
                    showFilterSheet = false
                },
                onReset = {
                    viewModel.onFilterChanged(null, true, true)
                    showFilterSheet = false
                }
            )
        }
    }

    if (uiState.isMarking) {
        val loading = stringResource(R.string.ui_loading)
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(Modifier.padding(22.dp), contentAlignment = Alignment.Center) {
                    TempoCircularLoadingIndicator(
                        modifier = Modifier.size(36.dp).semantics { contentDescription = loading },
                        strokeWidth = 3.dp
                    )
                }
            }
        }
    }

    val floatingInset = me.avinas.tempo.ui.navigation.LocalFloatingNavigationInset.current
    Box(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // Top Bar with scroll-aware elevation and studio glass styling
                val isScrolled by remember(listState) {
                    derivedStateOf {
                        listState.firstVisibleItemIndex > 0 ||
                            listState.firstVisibleItemScrollOffset > 0
                    }
                }
                val headerColor by androidx.compose.animation.animateColorAsState(
                    targetValue = if (isScrolled) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "historyHeaderColor"
                )

                Surface(
                    color = headerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                        Text(
                            text = stringResource(R.string.nav_history),
                            modifier = Modifier.padding(start = 16.dp, top = 10.dp),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Expressive native search field: a single tonal
                                // surface instead of nested glass, shadow and manual text UI.
                                val focusManager = LocalFocusManager.current
                                TextField(
                                    value = uiState.searchQuery,
                                    onValueChange = viewModel::onSearchQueryChanged,
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.extraLarge,
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.history_search_hint),
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.material_symbol_search),
                                            contentDescription = null
                                        )
                                    },
                                    trailingIcon = {
                                        if (uiState.searchQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = { viewModel.onSearchQueryChanged("") }
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = stringResource(
                                                        R.string.stats_search_clear
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        focusManager.clearFocus()
                                    }),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor =
                                        MaterialTheme.colorScheme.surfaceContainerHigh,
                                        unfocusedContainerColor =
                                        MaterialTheme.colorScheme.surfaceContainerHigh,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    )
                                )

                                IconButton(
                                    enabled =
                                    !uiState.isLoading && !uiState.isRefreshing &&
                                        !uiState.isMarking &&
                                        !uiState.searchPending && !uiState.loadFailed &&
                                        (
                                            uiState.rawItems.isNotEmpty() ||
                                                uiState.lastFmItems.isNotEmpty() ||
                                                uiState.archiveItems.isNotEmpty()
                                            ),
                                    onClick = {
                                        val events = (
                                            uiState.rawItems.take(5) +
                                                uiState.lastFmItems.take(5)
                                            )
                                            .distinctBy { it.id }.map {
                                                it.timestamp to
                                                    (it.title to it.artist)
                                            }
                                        val archived = uiState.archiveItems.take(5)
                                            .map {
                                                it.timestamp to (it.trackTitle to it.artistName)
                                            }
                                        shareHistory =
                                            (events + archived).sortedByDescending {
                                                it.first
                                            }.take(5).map { it.second }
                                    }
                                ) {
                                    Icon(
                                        painterResource(R.drawable.material_symbol_share),
                                        contentDescription = stringResource(R.string.share_history)
                                    )
                                }

                                // Filter Button
                                val isFilterActive = uiState.rangeDays != null ||
                                    !uiState.showSkips || !uiState.includeInferredTracking
                                val filterState = stringResource(
                                    if (isFilterActive) {
                                        R.string.history_filters_active
                                    } else {
                                        R.string.history_filters_inactive
                                    }
                                )

                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(
                                            HapticFeedbackType.TextHandleMove
                                        )
                                        if (walkthroughStep == WalkthroughStep.HISTORY_FILTER) {
                                            walkthrough.dismiss()
                                        }
                                        showFilterSheet = true
                                    },
                                    modifier = Modifier.size(48.dp)
                                        .then(
                                            if (walkthroughStep == WalkthroughStep.HISTORY_FILTER) {
                                                Modifier.onGloballyPositioned {
                                                    walkthrough.registerTarget(
                                                        WalkthroughStep.HISTORY_FILTER,
                                                        it
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .semantics { stateDescription = filterState },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = if (isFilterActive) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (isFilterActive) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            R.drawable.material_symbol_filter_list
                                        ),
                                        contentDescription = stringResource(
                                            R.string.history_filter_title
                                        ),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = {
                        scope.launch {
                            viewModel.refresh()
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    // List Content
                    HistoryListContent(
                        // Recent Activity section
                        groupedItems = uiState.groupedItems,
                        isLoading = uiState.isLoading,
                        isLoadingMore = uiState.isLoadingMore,
                        loadFailed = uiState.loadFailed,
                        pageFailed = uiState.pageFailed,
                        lastFmFailed = uiState.lastFmFailedPage != null,
                        onRetryLoad = { scope.launch { viewModel.refresh() } },
                        listState = listState,
                        viewModel = viewModel,
                        onDeleteEvent = ::queueDelete,
                        onNavigateToTrack = onNavigateToTrack,
                        // Last.fm History section
                        viewMode = uiState.viewMode,
                        hasArchiveData = uiState.hasArchiveData,
                        lastFmGroupedItems = uiState.lastFmGroupedItems,
                        archiveItems = uiState.archiveItems,
                        isLoadingArchive = uiState.isLoadingArchive,
                        hasMoreArchive = uiState.hasMoreArchive,
                        archiveLoadFailed = uiState.archiveLoadFailed,
                        archiveTrackCount = uiState.archiveTrackCount,
                        archiveTotalPlays = uiState.archiveTotalPlays,
                        isLoadingMoreLastFm = uiState.isLoadingMoreLastFm,
                        hasMoreLastFm = uiState.hasMoreLastFm,
                        onLoadMoreLastFm = viewModel::loadMoreLastFmHistory,
                        onViewModeChange = viewModel::setViewMode,
                        searchQuery = uiState.searchQuery,
                        onClearSearch = { viewModel.onSearchQueryChanged("") }
                    )

                    // Snackbar for feedback messages
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp + floatingInset),
                        snackbar = { snackbarData ->
                            TempoSnackbar(snackbarData)
                        }
                    )
                } // end PullToRefreshBox
            } // Column: header and scrollable content
        }
    }
}
