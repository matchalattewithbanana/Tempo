package me.avinas.tempo.ui.history

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.analytics.AnalyticsTracker
import me.avinas.tempo.data.analytics.FeatureFirstUsed
import me.avinas.tempo.data.analytics.TempoFeature
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.data.local.dao.LastFmImportMetadataDao
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.entities.ManualContentRuleResolver
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.repository.ListeningRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackRepository
import me.avinas.tempo.data.stats.TimeRange

private val GroupDateFormatter = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.getDefault())

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val statsRepository: StatsRepository,
    private val listeningRepository: ListeningRepository,
    private val trackRepository: TrackRepository,
    private val manualContentMarkDao: me.avinas.tempo.data.local.dao.ManualContentMarkDao,
    private val userPreferencesDao: me.avinas.tempo.data.local.dao.UserPreferencesDao,
    private val lastFmImportMetadataDao: LastFmImportMetadataDao,
    private val scrobbleArchiveDao: ScrobbleArchiveDao,
    private val tracker: AnalyticsTracker,
    private val transactionRunner: DatabaseTransactionRunner
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    private var searchJob: kotlinx.coroutines.Job? = null
    private var historyLoadJob: kotlinx.coroutines.Job? = null
    private var archiveLoadJob: kotlinx.coroutines.Job? = null
    private var groupedArchiveJob: kotlinx.coroutines.Job? = null
    private var groupedArchiveStart: Long? = null
    private var groupedArchiveMaxId: Long? = null
    private var groupedArchiveLoadedPages = 0
    private var groupedArchiveRefreshFailed = false
    internal var groupedArchiveDispatcher: kotlinx.coroutines.CoroutineDispatcher =
        kotlinx.coroutines.Dispatchers.IO
    private var loadGeneration = 0L

    private fun invalidateHistoryLoads() {
        loadGeneration++
        historyLoadJob?.cancel()
        archiveLoadJob?.cancel()
        groupedArchiveJob?.cancel()
        // Canceled jobs no longer get to clear their transient loading flags.
        _uiState.update {
            it.copy(
                isLoadingMore = false,
                isLoadingMoreLastFm = false,
                isRefreshing = false,
                isLoadingArchive = false
            )
        }
    }

    // Cached import boundary (calculated once on init)
    private var importBoundaryTimestamp: Long? = null
    private var hasLastFmImport: Boolean = false
    private var viewModeInitialized = false
    private var viewModeInitJob: kotlinx.coroutines.Job? = null

    private val dataRevision = MutableStateFlow(0L)
    private var loadedRead: Triple<Long, LocalDate, ZoneId>? = null

    private fun readStamp(): Triple<Long, LocalDate, ZoneId> {
        val zone = ZoneId.systemDefault()
        return Triple(dataRevision.value, LocalDate.now(zone), zone)
    }

    init {
        viewModelScope.launch {
            statsRepository.observeListeningStatsChanges().collect {
                dataRevision.update { it + 1 }
            }
        }
        initializeViewMode()
    }

    /**
     * Initialize view mode based on import status.
     * If user has Last.fm import, use SEPARATED mode with two sections.
     * Otherwise, use UNIFIED mode showing all history together.
     */
    private fun initializeViewMode() {
        if (viewModeInitJob?.isActive == true) return
        viewModeInitJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                // Check for completed Last.fm import
                val lastImport = lastFmImportMetadataDao.getLatestCompleted()

                if (lastImport != null) {
                    hasLastFmImport = true
                    importBoundaryTimestamp = lastImport.importStartedAt

                    _uiState.update {
                        it.copy(
                            viewMode = HistoryViewMode.SEPARATED,
                            recentBoundaryDate = importBoundaryTimestamp
                        )
                    }

                    Log.d(TAG, "Last.fm import found. Using SEPARATED mode.")
                } else {
                    // No import - use unified mode
                    hasLastFmImport = false
                    importBoundaryTimestamp = null
                    _uiState.update {
                        it.copy(
                            viewMode = HistoryViewMode.UNIFIED
                        )
                    }
                }

                viewModeInitialized = true
                loadHistory()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e(TAG, "Error initializing history", failure)
                _uiState.update { it.copy(isLoading = false, loadFailed = true) }
            }
        }
    }

    /** Retained navigation destinations should not run passive history queries offscreen. */
    suspend fun observeWhileVisible() {
        dataRevision
            .debounce(300)
            .conflate()
            .collect {
                val generation = loadGeneration
                viewModeInitJob?.join()
                searchJob?.join()
                historyLoadJob?.join()
                archiveLoadJob?.join()
                groupedArchiveJob?.join()
                if (generation != loadGeneration) return@collect
                val state = _uiState.value
                if (loadedRead == readStamp() && !state.loadFailed &&
                    state.lastFmFailedPage == null &&
                    !state.archiveLoadFailed
                ) {
                    return@collect
                }
                if (viewModeInitialized && state.page == 0 && state.lastFmPage == 0 &&
                    state.archiveItems.size <= 50 &&
                    !state.searchPending && !state.isRefreshing && !state.isMarking &&
                    !suppressObserverRefresh
                ) {
                    loadHistory(preserveArchiveWindow = true)
                    historyLoadJob?.join()
                    archiveLoadJob?.join()
                    groupedArchiveJob?.join()
                }
            }
    }

    /** Pull-to-refresh handler. */
    suspend fun refresh() {
        if (_uiState.value.isRefreshing) return
        if (!viewModeInitialized) {
            initializeViewMode()
            viewModeInitJob?.join()
            return
        }
        val preserveArchiveWindow = !_uiState.value.searchPending
        searchJob?.cancel()
        invalidateHistoryLoads()
        val generation = loadGeneration
        _uiState.update { state ->
            val requested = if (preserveArchiveWindow) {
                state
            } else {
                state.copy(
                    page = 0,
                    rawItems = emptyList(),
                    groupedItems = emptyMap(),
                    lastFmPage = 0,
                    lastFmItems = emptyList(),
                    lastFmGroupedItems = emptyMap(),
                    lastFmFailedPage = null,
                    archiveItems = emptyList(),
                    hasMoreArchive = false,
                    archiveLoadFailed = false,
                    loadFailed = false,
                    pageFailed = false
                )
            }
            requested.copy(
                isRefreshing = true,
                searchPending = false,
                isLoading =
                requested.rawItems.isEmpty() && requested.lastFmItems.isEmpty() &&
                    requested.archiveItems.isEmpty()
            )
        }
        try {
            fetchHistoryForRefresh(generation, preserveArchiveWindow)
        } finally {
            if (generation == loadGeneration) {
                _uiState.update { it.copy(isRefreshing = false, isLoading = false) }
            }
        }
    }

    /**
     * Awaitable version of history loading used by pull-to-refresh.
     * Mirrors the logic in loadHistory() / loadLastFmHistory() but runs sequentially.
     */
    private suspend fun fetchHistoryForRefresh(generation: Long, preserveArchiveWindow: Boolean) {
        val read = readStamp()
        var loadingLastFm = false
        loadGroupedArchive(isLoadMore = false, preserveWindow = preserveArchiveWindow)
        try {
            val currentState = _uiState.value
            val prefs =
                userPreferencesDao.getSync()
                    ?: me.avinas.tempo.data.local.entities.UserPreferences()
            val filterPodcasts = prefs.filterPodcasts
            val filterAudiobooks = prefs.filterAudiobooks
            val searchQuery = currentState.searchQuery.takeIf { it.isNotBlank() }

            val separated = currentState.viewMode == HistoryViewMode.SEPARATED && hasLastFmImport
            val window = loadHistoryWindow(currentState.page) { page ->
                if (separated) {
                    statsRepository.getHistoryExcludingLastFm(
                        searchQuery = searchQuery,
                        startTime = currentState.rangeStart(),
                        endTime = null,
                        includeSkips = currentState.showSkips,
                        includeInferredTracking = currentState.includeInferredTracking,
                        filterPodcasts = filterPodcasts,
                        filterAudiobooks = filterAudiobooks,
                        page = page
                    )
                } else {
                    statsRepository.getHistory(
                        timeRange = TimeRange.ALL_TIME,
                        searchQuery = searchQuery,
                        startTime = currentState.rangeStart(),
                        endTime = null,
                        includeSkips = currentState.showSkips,
                        includeInferredTracking = currentState.includeInferredTracking,
                        filterPodcasts = filterPodcasts,
                        filterAudiobooks = filterAudiobooks,
                        page = page
                    )
                }
            }
            val shouldShowCoachMark = window.items.isNotEmpty() && !prefs.hasSeenHistoryCoachMark
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (generation != loadGeneration) return
            _uiState.update { state ->
                state.copy(
                    rawItems = window.items,
                    groupedItems = groupHistoryItems(window.items),
                    isLoading = false,
                    isLoadingMore = false,
                    loadFailed = false,
                    pageFailed = false,
                    page = window.lastPage,
                    hasMore = window.hasMore,
                    showCoachMark = shouldShowCoachMark
                )
            }

            if (separated) {
                loadingLastFm = true
                val lastFm = loadHistoryWindow(currentState.lastFmPage) { page ->
                    statsRepository.getHistoryLastFmOnly(
                        searchQuery = searchQuery,
                        startTime = currentState.rangeStart(),
                        endTime = null,
                        includeSkips = currentState.showSkips,
                        includeInferredTracking = currentState.includeInferredTracking,
                        filterPodcasts = filterPodcasts,
                        filterAudiobooks = filterAudiobooks,
                        page = page
                    )
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (generation != loadGeneration) return
                _uiState.update { state ->
                    state.copy(
                        lastFmItems = lastFm.items,
                        lastFmGroupedItems = groupHistoryItems(lastFm.items),
                        isLoadingMoreLastFm = false,
                        lastFmFailedPage = null,
                        lastFmPage = lastFm.lastPage,
                        hasMoreLastFm = lastFm.hasMore
                    )
                }
            }
            groupedArchiveJob?.join()
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (generation == loadGeneration && !_uiState.value.archiveLoadFailed) {
                loadedRead = read
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Error during pull-to-refresh", e)
            if (generation == loadGeneration) {
                _uiState.update {
                    if (loadingLastFm) {
                        it.copy(isLoading = false, lastFmFailedPage = 0)
                    } else {
                        it.copy(isLoading = false, isLoadingMore = false, loadFailed = true)
                    }
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        if (_uiState.value.searchQuery == query) return
        searchJob?.cancel()
        invalidateHistoryLoads()
        _uiState.update { it.copy(searchQuery = query, searchPending = true) }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(500) // Debounce
            _uiState.update {
                it.copy(
                    searchPending = false,
                    page = 0,
                    rawItems = emptyList(),
                    groupedItems = emptyMap(),
                    loadFailed = false,
                    pageFailed = false,
                    lastFmFailedPage = null,
                    // Reset Last.fm section too
                    lastFmItems = emptyList(),
                    lastFmGroupedItems = emptyMap(),
                    lastFmPage = 0,
                    hasMoreLastFm = true,
                    archiveItems = emptyList(),
                    hasMoreArchive = false,
                    archiveLoadFailed = false,
                    isLoading = true
                )
            }
            loadHistory()
        }
    }

    fun onFilterChanged(rangeDays: Int?, showSkips: Boolean, includeInferredTracking: Boolean) {
        searchJob?.cancel()
        // Deliberate (the filter sheet was applied), unlike the per-keystroke search callback.
        tracker.track(FeatureFirstUsed(TempoFeature.HISTORY_FILTER))
        _uiState.update {
            it.copy(
                rangeDays = rangeDays,
                searchPending = false,
                showSkips = showSkips,
                includeInferredTracking = includeInferredTracking,
                page = 0,
                rawItems = emptyList(),
                groupedItems = emptyMap(),
                loadFailed = false,
                pageFailed = false,
                lastFmFailedPage = null,
                // Reset Last.fm section too
                lastFmItems = emptyList(),
                lastFmGroupedItems = emptyMap(),
                lastFmPage = 0,
                hasMoreLastFm = true,
                archiveItems = emptyList(),
                hasMoreArchive = false,
                archiveLoadFailed = false,
                isLoading = true
            )
        }
        loadHistory()
    }

    /**
     * Switch between RECENT and ALL_TIME view modes.
     */
    fun setViewMode(mode: HistoryViewMode) {
        tracker.track(FeatureFirstUsed(TempoFeature.HISTORY_VIEW_MODE))
        if (_uiState.value.viewMode == mode) return
        searchJob?.cancel()

        _uiState.update {
            it.copy(
                viewMode = mode,
                searchPending = false,
                page = 0,
                rawItems = emptyList(),
                groupedItems = emptyMap(),
                loadFailed = false,
                pageFailed = false,
                lastFmFailedPage = null,
                // Reset Last.fm section too
                lastFmItems = emptyList(),
                lastFmGroupedItems = emptyMap(),
                lastFmPage = 0,
                hasMoreLastFm = true,
                archiveItems = emptyList(),
                hasMoreArchive = false,
                archiveLoadFailed = false,
                isLoading = true
            )
        }
        loadHistory()
    }

    fun loadMore() {
        if (_uiState.value.let {
                it.isLoading || it.isRefreshing || it.searchPending ||
                    it.isLoadingMore ||
                    it.loadFailed ||
                    it.pageFailed ||
                    !it.hasMore
            }
        ) {
            return
        }
        _uiState.update { it.copy(isLoadingMore = true) }
        loadHistory(isLoadMore = true)
    }

    fun retryNextPage() {
        if (_uiState.value.let {
                it.isLoading || it.isRefreshing || it.searchPending ||
                    it.isLoadingMore ||
                    !it.pageFailed
            }
        ) {
            return
        }
        _uiState.update { it.copy(pageFailed = false) }
        loadMore()
    }

    fun retryLastFm() {
        if (_uiState.value.let {
                it.isLoading || it.isRefreshing || it.searchPending ||
                    it.isLoadingMoreLastFm
            }
        ) {
            return
        }
        val page = _uiState.value.lastFmFailedPage ?: return
        _uiState.update { it.copy(lastFmFailedPage = null, isLoadingMoreLastFm = true) }
        loadLastFmHistory(isLoadMore = page > 0)
    }

    /**
     * Load more items for the Last.fm history section (separate pagination).
     */
    fun loadMoreLastFmHistory() {
        if (_uiState.value.let {
                it.isLoading || it.isRefreshing || it.searchPending ||
                    it.isLoadingMoreLastFm ||
                    !it.hasMoreLastFm ||
                    it.lastFmFailedPage != null
            }
        ) {
            return
        }
        _uiState.update { it.copy(isLoadingMoreLastFm = true) }
        loadLastFmHistory(isLoadMore = true)
    }

    /**
     * Main history loading function.
     * In SEPARATED mode: Loads "Recent Activity" (non-Last.fm events)
     * In UNIFIED mode: Loads all events combined
     */
    private fun loadHistory(isLoadMore: Boolean = false, preserveArchiveWindow: Boolean = false) {
        if (!isLoadMore) invalidateHistoryLoads()
        val generation = loadGeneration
        val read = readStamp()
        if (!isLoadMore) {
            loadGroupedArchive(
                isLoadMore = false,
                preserveWindow = preserveArchiveWindow
            )
        }
        historyLoadJob = viewModelScope.launch {
            try {
                val currentState = _uiState.value
                val page = if (isLoadMore) currentState.page + 1 else 0

                // Get user preferences for content filtering
                val prefs =
                    userPreferencesDao.getSync()
                        ?: me.avinas.tempo.data.local.entities.UserPreferences()
                val filterPodcasts = prefs.filterPodcasts
                val filterAudiobooks = prefs.filterAudiobooks

                val searchQuery = currentState.searchQuery.takeIf { it.isNotBlank() }

                if (currentState.viewMode == HistoryViewMode.SEPARATED && hasLastFmImport) {
                    // SEPARATED MODE: Load only non-Last.fm events for "Recent Activity"
                    val result = statsRepository.getHistoryExcludingLastFm(
                        searchQuery = searchQuery,
                        startTime = currentState.rangeStart(),
                        endTime = null,
                        includeSkips = currentState.showSkips,
                        includeInferredTracking = currentState.includeInferredTracking,
                        filterPodcasts = filterPodcasts,
                        filterAudiobooks = filterAudiobooks,
                        page = page
                    )

                    // Offset pagination shifts under live inserts, so page N+1 can
                    // overlap page N's tail. Dedup by id: duplicates become
                    // duplicate Lazy keys -> subcompose crash mid-fling.
                    val newItems = if (currentState.rawItems.isEmpty() || !isLoadMore) {
                        result.items
                    } else {
                        (currentState.rawItems + result.items).distinctBy { it.id }
                    }

                    val shouldShowCoachMark =
                        newItems.isNotEmpty() && !prefs.hasSeenHistoryCoachMark
                    if (generation != loadGeneration) return@launch

                    _uiState.update { state ->
                        if (generation != loadGeneration) return@update state
                        val grouped = groupHistoryItems(newItems)
                        state.copy(
                            rawItems = newItems,
                            groupedItems = grouped,
                            isLoading = false,
                            isLoadingMore = false,
                            loadFailed = false,
                            pageFailed = false,
                            page = page,
                            hasMore = result.hasMore,
                            showCoachMark = shouldShowCoachMark
                        )
                    }

                    // Also load Last.fm history section if first load
                    if (!isLoadMore && generation == loadGeneration) {
                        loadLastFmHistory(isLoadMore = false)
                    }
                } else {
                    // UNIFIED MODE: Load all events combined (original behavior)
                    val result = statsRepository.getHistory(
                        timeRange = TimeRange.ALL_TIME,
                        searchQuery = searchQuery,
                        startTime = currentState.rangeStart(),
                        endTime = null,
                        includeSkips = currentState.showSkips,
                        includeInferredTracking = currentState.includeInferredTracking,
                        filterPodcasts = filterPodcasts,
                        filterAudiobooks = filterAudiobooks,
                        page = page
                    )

                    val newItemsUnified = if (currentState.rawItems.isEmpty() || !isLoadMore) {
                        result.items
                    } else {
                        (currentState.rawItems + result.items).distinctBy { it.id }
                    }

                    val shouldShowCoachMark =
                        newItemsUnified.isNotEmpty() && !prefs.hasSeenHistoryCoachMark
                    if (generation != loadGeneration) return@launch

                    _uiState.update { state ->
                        if (generation != loadGeneration) return@update state
                        val grouped = groupHistoryItems(newItemsUnified)
                        state.copy(
                            rawItems = newItemsUnified,
                            groupedItems = grouped,
                            isLoading = false,
                            isLoadingMore = false,
                            loadFailed = false,
                            pageFailed = false,
                            page = page,
                            hasMore = result.hasMore,
                            showCoachMark = shouldShowCoachMark
                        )
                    }
                }
                if (!isLoadMore && generation == loadGeneration) {
                    loadedRead = read
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Error loading history", e)
                if (generation != loadGeneration) return@launch
                _uiState.update {
                    if (generation != loadGeneration) return@update it
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        loadFailed = !isLoadMore,
                        pageFailed = isLoadMore
                    )
                }
            }
        }
    }

    /**
     * Load Last.fm history section (imported events + archive).
     * Only used in SEPARATED mode.
     */
    private fun loadLastFmHistory(isLoadMore: Boolean = false) {
        archiveLoadJob?.cancel()
        val generation = loadGeneration
        archiveLoadJob = viewModelScope.launch {
            try {
                val currentState = _uiState.value
                val page = if (isLoadMore) currentState.lastFmPage + 1 else 0

                val prefs =
                    userPreferencesDao.getSync()
                        ?: me.avinas.tempo.data.local.entities.UserPreferences()
                val filterPodcasts = prefs.filterPodcasts
                val filterAudiobooks = prefs.filterAudiobooks
                val searchQuery = currentState.searchQuery.takeIf { it.isNotBlank() }

                // Load Last.fm imported events from listening_events table
                val result = statsRepository.getHistoryLastFmOnly(
                    searchQuery = searchQuery,
                    startTime = currentState.rangeStart(),
                    endTime = null,
                    includeSkips = currentState.showSkips,
                    includeInferredTracking = currentState.includeInferredTracking,
                    filterPodcasts = filterPodcasts,
                    filterAudiobooks = filterAudiobooks,
                    page = page
                )

                val newLastFmItems = if (currentState.lastFmItems.isEmpty() || !isLoadMore) {
                    result.items
                } else {
                    (currentState.lastFmItems + result.items).distinctBy { it.id }
                }

                if (generation != loadGeneration) return@launch
                _uiState.update { state ->
                    if (generation != loadGeneration) return@update state
                    val groupedLastFm = groupHistoryItems(newLastFmItems)
                    state.copy(
                        lastFmItems = newLastFmItems,
                        lastFmGroupedItems = groupedLastFm,
                        isLoadingMoreLastFm = false,
                        lastFmFailedPage = null,
                        lastFmPage = page,
                        hasMoreLastFm = result.hasMore
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Error loading Last.fm history", e)
                if (generation == loadGeneration) {
                    _uiState.update {
                        it.copy(
                            isLoadingMoreLastFm = false,
                            lastFmFailedPage = if (isLoadMore) it.lastFmPage + 1 else 0
                        )
                    }
                }
            }
        }
    }

    /** Independent archive pagination, usable in either history mode. */
    fun loadMoreArchiveHistory() {
        val state = _uiState.value
        if (state.isLoading || state.isRefreshing || state.searchPending ||
            state.isLoadingArchive
        ) {
            return
        }
        if (!state.hasMoreArchive && !state.archiveLoadFailed) return
        if (groupedArchiveRefreshFailed) {
            loadGroupedArchive(isLoadMore = false, preserveWindow = true)
        } else {
            loadGroupedArchive(isLoadMore = state.archiveItems.isNotEmpty())
        }
    }

    private fun loadGroupedArchive(isLoadMore: Boolean, preserveWindow: Boolean = false) {
        groupedArchiveJob?.cancel()
        val generation = loadGeneration
        val state = _uiState.value
        val keepWindow = !isLoadMore && preserveWindow && state.archiveItems.isNotEmpty()
        val targetPages = if (keepWindow) groupedArchiveLoadedPages.coerceAtLeast(1) else 1
        if (!isLoadMore && !keepWindow) {
            groupedArchiveStart = null
            groupedArchiveMaxId = null
            groupedArchiveLoadedPages = 0
        }
        // Until a replacement window commits, retry a failed refresh from
        // its first page rather than appending to a stale cursor.
        if (!isLoadMore) groupedArchiveRefreshFailed = true
        val start = if (isLoadMore) groupedArchiveStart else state.rangeStart()
        val maxId = if (isLoadMore) groupedArchiveMaxId else null
        val cursor = if (isLoadMore) {
            state.archiveItems.lastOrNull()?.let {
                GroupedArchiveCursor(it.timestamp, it.archiveId)
            }
        } else {
            null
        }
        _uiState.update {
            it.copy(
                isLoadingArchive = true,
                archiveLoadFailed = false,
                archiveItems = if (isLoadMore || keepWindow) it.archiveItems else emptyList(),
                hasMoreArchive = if (isLoadMore || keepWindow) it.hasMoreArchive else false
            )
        }
        groupedArchiveJob = viewModelScope.launch {
            try {
                val summary = if (isLoadMore) null else scrobbleArchiveDao.getArchiveSummary()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (generation != loadGeneration) return@launch
                if (summary != null && summary.tracks == 0) {
                    groupedArchiveStart = start
                    groupedArchiveMaxId = null
                    groupedArchiveLoadedPages = 0
                    groupedArchiveRefreshFailed = false
                    _uiState.update {
                        it.copy(
                            hasArchiveData = false,
                            archiveTrackCount = summary.tracks,
                            archiveTotalPlays = summary.plays,
                            archiveItems = emptyList(),
                            hasMoreArchive = false,
                            isLoadingArchive = false
                        )
                    }
                    return@launch
                }
                var page = scrobbleArchiveDao.loadGroupedArchivePage(
                    query = state.searchQuery,
                    startTime = start,
                    endTime = null,
                    after = cursor,
                    maxId = maxId,
                    dispatcher = groupedArchiveDispatcher
                )
                val items = page.items.toMutableList()
                val snapshotMaxId = page.maxId
                var pagesLoaded = 1
                while (pagesLoaded < targetPages && page.hasMore) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val last = page.items.lastOrNull() ?: break
                    page = scrobbleArchiveDao.loadGroupedArchivePage(
                        query = state.searchQuery,
                        startTime = start,
                        endTime = null,
                        after = GroupedArchiveCursor(last.timestamp, last.archiveId),
                        maxId = snapshotMaxId,
                        dispatcher = groupedArchiveDispatcher
                    )
                    items.addAll(page.items)
                    pagesLoaded++
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (generation != loadGeneration) return@launch
                groupedArchiveStart = start
                groupedArchiveMaxId = snapshotMaxId
                groupedArchiveLoadedPages =
                    if (isLoadMore) groupedArchiveLoadedPages + pagesLoaded else pagesLoaded
                groupedArchiveRefreshFailed = false
                _uiState.update { current ->
                    current.copy(
                        hasArchiveData = summary?.let { it.tracks > 0 } ?: current.hasArchiveData,
                        archiveTrackCount = summary?.tracks ?: current.archiveTrackCount,
                        archiveTotalPlays = summary?.plays ?: current.archiveTotalPlays,
                        archiveItems = (if (isLoadMore) current.archiveItems + items else items)
                            .distinctBy { it.archiveId },
                        hasMoreArchive = page.hasMore,
                        isLoadingArchive = false
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e(TAG, "Error loading grouped archive history", failure)
                if (generation == loadGeneration) {
                    if (!isLoadMore) groupedArchiveRefreshFailed = true
                    _uiState.update { it.copy(isLoadingArchive = false, archiveLoadFailed = true) }
                }
            }
        }
    }

    private fun groupHistoryItems(items: List<HistoryItem>): Map<String, List<HistoryItem>> {
        val today = Instant.now().atZone(ZoneId.systemDefault()).toLocalDate()
        val yesterday = today.minusDays(1)
        val dateFormatter = GroupDateFormatter

        return items.groupBy { item ->
            val itemDate = Instant.ofEpochMilli(
                item.timestamp
            ).atZone(ZoneId.systemDefault()).toLocalDate()
            when {
                itemDate.isEqual(today) -> "Today"
                itemDate.isEqual(yesterday) -> "Yesterday"
                else -> itemDate.format(dateFormatter)
            }
        }
    }

    // Track pending deletes to prevent double-delete attempts
    private val pendingDeletes = mutableSetOf<Long>()

    // Suppress observer-triggered refresh during delete operations
    // Deletion updates the visible rows directly after the write succeeds.
    @Volatile
    private var suppressObserverRefresh = false

    /**
     * Delete a listening event from the database.
     * Also deletes the associated track if it has no other listening events.
     */
    fun deleteListeningEvent(id: Long) {
        if (!pendingDeletes.add(id)) return
        suppressObserverRefresh = true
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val item = (state.rawItems + state.lastFmItems).firstOrNull { it.id == id }
                if (item == null) {
                    _uiState.update { it.copy(mutationError = R.string.history_delete_failed) }
                    return@launch
                }

                val deleted = transactionRunner.run {
                    if (listeningRepository.deleteById(id) <= 0) {
                        false
                    } else {
                        // Keep orphan cleanup in the same Room transaction as the event delete.
                        // A concurrent tracker insert cannot slip between the emptiness check and
                        // track removal and accidentally lose a newly recorded play.
                        if (listeningRepository.getEventsForTrack(item.track_id).isEmpty()) {
                            trackRepository.deleteById(item.track_id)
                        }
                        true
                    }
                }
                if (!deleted) {
                    _uiState.update { it.copy(mutationError = R.string.history_delete_failed) }
                    return@launch
                }

                if (historyLoadJob?.isActive == true || archiveLoadJob?.isActive == true ||
                    _uiState.value.isRefreshing
                ) {
                    invalidateHistoryLoads()
                    _uiState.update { it.copy(isLoading = false) }
                }
                _uiState.update { current ->
                    val recent = current.rawItems.filterNot { it.id == id }
                    val lastFm = current.lastFmItems.filterNot { it.id == id }
                    current.copy(
                        rawItems = recent,
                        groupedItems = groupHistoryItems(recent),
                        lastFmItems = lastFm,
                        lastFmGroupedItems = groupHistoryItems(lastFm)
                    )
                }
                statsRepository.invalidateCache()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e(TAG, "Error deleting listening event", failure)
                _uiState.update { it.copy(mutationError = R.string.history_delete_failed) }
            } finally {
                pendingDeletes.remove(id)
                suppressObserverRefresh = pendingDeletes.isNotEmpty()
            }
        }
    }

    /** Save a title exception and correct matching history without deleting the track or rule. */
    fun markContent(trackId: Long, contentType: String, deleteFromHistory: Boolean) {
        tracker.track(FeatureFirstUsed(TempoFeature.MANUAL_CONTENT_MARK))
        viewModelScope.launch {
            _uiState.update { it.copy(isMarking = true) }
            try {
                val track = trackRepository.getById(trackId).first() ?: run {
                    _uiState.update {
                        it.copy(
                            isMarking = false,
                            mutationError = R.string.history_correction_failed
                        )
                    }
                    return@launch
                }

                // 1. Save the block pattern for future content. "Unknown Artist" is a
                // transient metadata placeholder, so binding an exact TITLE_ARTIST rule to it
                // would stop matching as soon as the real artist/channel is discovered.
                val hasStableArtist = !me.avinas.tempo.utils.ArtistParser.isUnknownArtist(
                    track.artist
                )
                val mark = me.avinas.tempo.data.local.entities.ManualContentMark(
                    targetTrackId = trackId,
                    patternType = if (hasStableArtist) "TITLE_ARTIST" else "TITLE",
                    originalTitle = track.title,
                    originalArtist = if (hasStableArtist) track.artist else "",
                    patternValue = track.title,
                    contentType = contentType,
                    markedAt = System.currentTimeMillis()
                )
                transactionRunner.run {
                    manualContentMarkDao.insertMark(mark)
                    Log.d(
                        TAG,
                        "Saved block pattern for '${track.title}' by '${track.artist}' as $contentType"
                    )

                    // Enable content filtering if not already enabled.
                    val prefs =
                        userPreferencesDao.getSync()
                            ?: me.avinas.tempo.data.local.entities.UserPreferences()
                    val updatedPrefs = when (contentType) {
                        "PODCAST" -> if (!prefs.filterPodcasts) {
                            prefs.copy(
                                filterPodcasts = true
                            )
                        } else {
                            prefs
                        }
                        "AUDIOBOOK" -> if (!prefs.filterAudiobooks) {
                            prefs.copy(
                                filterAudiobooks = true
                            )
                        } else {
                            prefs
                        }
                        else -> prefs
                    }
                    val finalPrefs = if (!prefs.hasSeenHistoryCoachMark) {
                        updatedPrefs.copy(hasSeenHistoryCoachMark = true)
                    } else {
                        updatedPrefs
                    }
                    userPreferencesDao.upsert(finalPrefs)

                    val marks = manualContentMarkDao.getAllSync()
                    trackRepository.all().first()
                        .filter { ManualContentRuleResolver.matches(mark, it.title, it.artist) }
                        .forEach { matchingTrack ->
                            val effectiveType =
                                resolveEffectiveContentType(
                                    matchingTrack.title,
                                    matchingTrack.artist,
                                    marks
                                )
                            if (effectiveType == "ALWAYS_MUSIC") {
                                trackRepository.update(matchingTrack.copy(contentType = "MUSIC"))
                            } else if (deleteFromHistory) {
                                listeningRepository.deleteByTrackId(matchingTrack.id)
                            } else {
                                trackRepository.update(
                                    matchingTrack.copy(
                                        contentType =
                                        effectiveType ?: contentType
                                    )
                                )
                            }
                        }
                }
                val feedbackMsg = if (contentType == "ALWAYS_MUSIC") {
                    "Always Music saved for \"${track.title}\""
                } else if (deleteFromHistory) {
                    "Blocked \"${track.title}\" - removed matching plays from history & stats"
                } else {
                    "Classification updated for \"${track.title}\""
                }
                _uiState.update {
                    it.copy(showCoachMark = false, feedbackMessage = feedbackMsg, isMarking = false)
                }

                // Invalidate stats cache
                statsRepository.invalidateCache()

                // Refresh history
                loadHistory()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Error marking content", e)
                _uiState.update {
                    it.copy(mutationError = R.string.history_correction_failed, isMarking = false)
                }
            }
        }
    }

    /** Apply an artist correction while preserving more-specific Always Music exceptions. */
    fun markArtistContent(trackId: Long, contentType: String, deleteFromHistory: Boolean) {
        tracker.track(FeatureFirstUsed(TempoFeature.MANUAL_ARTIST_MARK))
        viewModelScope.launch {
            _uiState.update { it.copy(isMarking = true) }
            try {
                val track = trackRepository.getById(trackId).first() ?: run {
                    _uiState.update {
                        it.copy(
                            isMarking = false,
                            mutationError = R.string.history_correction_failed
                        )
                    }
                    return@launch
                }

                val artistName = track.artist
                if (me.avinas.tempo.utils.ArtistParser.isUnknownArtist(artistName)) {
                    _uiState.update {
                        it.copy(
                            feedbackMessage =
                            "Artist/channel is unknown — use the track-level correction instead",
                            isMarking = false
                        )
                    }
                    return@launch
                }

                // 1. Save the artist-level block pattern for future content
                val mark = me.avinas.tempo.data.local.entities.ManualContentMark(
                    targetTrackId = trackId,
                    patternType = "ARTIST",
                    originalTitle = "", // Empty - we match by artist only
                    originalArtist = artistName,
                    patternValue = artistName,
                    contentType = contentType,
                    markedAt = System.currentTimeMillis()
                )
                var affectedTracks = 0
                var protectedTracks = 0

                transactionRunner.run {
                    manualContentMarkDao.insertMark(mark)
                    Log.d(TAG, "Saved artist block pattern for '$artistName' as $contentType")

                    val prefs =
                        userPreferencesDao.getSync()
                            ?: me.avinas.tempo.data.local.entities.UserPreferences()
                    val updatedPrefs = when (contentType) {
                        "PODCAST" -> if (!prefs.filterPodcasts) {
                            prefs.copy(
                                filterPodcasts = true
                            )
                        } else {
                            prefs
                        }
                        "AUDIOBOOK" -> if (!prefs.filterAudiobooks) {
                            prefs.copy(
                                filterAudiobooks = true
                            )
                        } else {
                            prefs
                        }
                        else -> prefs
                    }
                    val finalPrefs = if (!prefs.hasSeenHistoryCoachMark) {
                        updatedPrefs.copy(hasSeenHistoryCoachMark = true)
                    } else {
                        updatedPrefs
                    }
                    userPreferencesDao.upsert(finalPrefs)

                    val artistTracks = trackRepository.all().first()
                        .filter { ManualContentRuleResolver.matches(mark, it.title, it.artist) }
                    val allMarks = manualContentMarkDao.getAllSync()
                    for (artistTrack in artistTracks) {
                        val effectiveType = resolveEffectiveContentType(
                            artistTrack.title,
                            artistTrack.artist,
                            allMarks
                        )

                        if (effectiveType == "ALWAYS_MUSIC") {
                            trackRepository.update(artistTrack.copy(contentType = "MUSIC"))
                            protectedTracks++
                            continue
                        }

                        if (deleteFromHistory) {
                            listeningRepository.deleteByTrackId(artistTrack.id)
                        } else {
                            trackRepository.update(
                                artistTrack.copy(contentType = effectiveType ?: contentType)
                            )
                        }
                        affectedTracks++
                    }
                }

                Log.d(
                    TAG,
                    "Applied artist correction '$contentType' to $affectedTracks track(s) " +
                        "for '$artistName'; " +
                        "preserved $protectedTracks more-specific ALWAYS_MUSIC exception(s)"
                )

                // Show success feedback
                val feedbackMsg = if (contentType == "ALWAYS_MUSIC") {
                    "Always Music saved for \"$artistName\"; more-specific exceptions kept"
                } else if (!deleteFromHistory) {
                    "Classification updated for \"$artistName\""
                } else if (protectedTracks > 0) {
                    "Blocked \"$artistName\" - kept $protectedTracks specific Always Music exception${if (protectedTracks == 1) "" else "s"}"
                } else {
                    "Blocked \"$artistName\" - removed all matching content from history & stats"
                }
                _uiState.update {
                    it.copy(showCoachMark = false, feedbackMessage = feedbackMsg, isMarking = false)
                }

                // Invalidate stats cache
                statsRepository.invalidateCache()

                // Refresh history
                loadHistory()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Error blocking artist", e)
                _uiState.update {
                    it.copy(mutationError = R.string.history_correction_failed, isMarking = false)
                }
            }
        }
    }

    /** Resolve manual content rules exactly like the tracking service. */
    private fun resolveEffectiveContentType(
        title: String,
        artist: String,
        marks: List<me.avinas.tempo.data.local.entities.ManualContentMark>
    ): String? = ManualContentRuleResolver.resolve(marks, title, artist)?.contentType?.uppercase()

    fun clearMutationError() {
        _uiState.update { it.copy(mutationError = null) }
    }

    fun clearFeedbackMessage() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    companion object {
        private const val TAG = "HistoryViewModel"
    }
}
