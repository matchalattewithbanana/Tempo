package me.avinas.tempo.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.repository.observeClockChanges
import me.avinas.tempo.data.repository.withCurrentArtwork
import me.avinas.tempo.data.stats.InsightCardData
import me.avinas.tempo.data.stats.InsightType
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.ui.appearance.AppearanceHomeSection
import me.avinas.tempo.ui.appearance.AppearanceNowListening
import me.avinas.tempo.ui.appearance.AppearanceStatsRange
import me.avinas.tempo.ui.components.LevelUpOverlay
import me.avinas.tempo.ui.components.LiveNowPlayingCard
import me.avinas.tempo.ui.components.LocalWalkthroughController
import me.avinas.tempo.ui.components.TempoEmblemStyle
import me.avinas.tempo.ui.components.TimePeriodMenu
import me.avinas.tempo.ui.components.WalkthroughStep
import me.avinas.tempo.ui.home.components.HabitInsightData
import me.avinas.tempo.ui.home.components.HeroCard
import me.avinas.tempo.ui.home.components.HomeAppBar
import me.avinas.tempo.ui.home.components.InsightFeed
import me.avinas.tempo.ui.home.components.QuickStatsRow
import me.avinas.tempo.ui.home.components.RateAppBottomSheet
import me.avinas.tempo.ui.home.components.SpotlightStoryCard
import me.avinas.tempo.ui.home.components.TodaysListenWidget
import me.avinas.tempo.ui.home.components.TodaysOverviewOverlay
import me.avinas.tempo.ui.onboarding.FinishSetupCard
import me.avinas.tempo.ui.permissions.isNotificationListenerEnabled
import me.avinas.tempo.ui.spotlight.SpotlightPeriodFormatter
import me.avinas.tempo.ui.state.LoadIssue
import me.avinas.tempo.ui.state.resolveUiState
import me.avinas.tempo.ui.state.screenStateItems
import me.avinas.tempo.ui.stats.StatsShareDialog
import me.avinas.tempo.ui.stats.StatsTab
import me.avinas.tempo.ui.theme.InsightAcousticness
import me.avinas.tempo.ui.theme.InsightBinge
import me.avinas.tempo.ui.theme.InsightDanceability
import me.avinas.tempo.ui.theme.InsightDiscovery
import me.avinas.tempo.ui.theme.InsightEnergy
import me.avinas.tempo.ui.theme.InsightMood
import me.avinas.tempo.ui.theme.InsightPeakTime
import me.avinas.tempo.ui.theme.InsightTempo
import me.avinas.tempo.ui.theme.LocalTempoAppearance
import me.avinas.tempo.ui.theme.TextTertiary
import me.avinas.tempo.utils.ReviewUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    analyticsDisclosureViewModel: AnalyticsDisclosureViewModel = hiltViewModel(),
    onNavigateToStats: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToTrack: (Long) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToSpotlight: (TimeRange?, Boolean) -> Unit,
    onNavigateToSupportedApps: () -> Unit,
    onNavigateToProfile: () -> Unit = {},
    onResumeSetup: (() -> Unit)? = null,
    scrollToTop: Boolean = false,
    onScrollToTopHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val setupContext = LocalContext.current
    var trackingReady by remember(setupContext) {
        mutableStateOf(isNotificationListenerEnabled(setupContext))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        trackingReady = isNotificationListenerEnabled(setupContext)
    }
    val dashboardState by viewModel.uiState.collectAsStateWithLifecycle()
    val trackArtwork by viewModel.trackArtwork.collectAsStateWithLifecycle(
        initialValue = emptyMap()
    )
    val artistArtwork by viewModel.artistArtwork.collectAsStateWithLifecycle(
        initialValue = emptyMap()
    )
    val uiState = remember(dashboardState, trackArtwork, artistArtwork) {
        if (trackArtwork.isEmpty() && artistArtwork.isEmpty()) {
            dashboardState
        } else {
            dashboardState.copy(
                topTrack = dashboardState.topTrack?.withCurrentArtwork(trackArtwork),
                spotlightTopTrack = dashboardState.spotlightTopTrack?.withCurrentArtwork(
                    trackArtwork
                ),
                todayTopTrack = dashboardState.todayTopTrack?.withCurrentArtwork(trackArtwork),
                todayTopTracks = dashboardState.todayTopTracks.map {
                    it.withCurrentArtwork(trackArtwork)
                },
                topArtist = dashboardState.topArtist?.withCurrentArtwork(artistArtwork),
                todayTopArtist = dashboardState.todayTopArtist?.withCurrentArtwork(artistArtwork),
                todayTopArtists = dashboardState.todayTopArtists.map {
                    it.withCurrentArtwork(artistArtwork)
                }
            )
        }
    }
    val flags by viewModel.flagsState.collectAsStateWithLifecycle()
    val analyticsDisclosure by analyticsDisclosureViewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLaunchingReview by remember { mutableStateOf(false) }
    var showTodaysOverview by remember { mutableStateOf(false) }
    LaunchedEffect(
        showTodaysOverview,
        uiState.todayOverview?.totalListeningTimeMs,
        uiState.todayOverview?.totalPlayCount
    ) {
        if (showTodaysOverview) {
            viewModel.loadTodayDetails()
        } else {
            viewModel.clearTodayDetails()
        }
    }
    // Saved in DataStore so a compact or expanded Home remains your choice.
    val showExtendedInsights by viewModel.expandedInsights.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    LaunchedEffect(scrollToTop, lazyListState) {
        if (scrollToTop) {
            lazyListState.scrollToItem(0)
            onScrollToTopHandled()
        }
    }

    val appearance = LocalTempoAppearance.current
    val startPeriod = when (appearance.homeStartPeriod) {
        AppearanceStatsRange.TODAY -> TimeRange.TODAY
        AppearanceStatsRange.WEEK -> TimeRange.THIS_WEEK
        AppearanceStatsRange.MONTH -> TimeRange.THIS_MONTH
        AppearanceStatsRange.YEAR -> TimeRange.THIS_YEAR
        AppearanceStatsRange.ALL_TIME -> TimeRange.ALL_TIME
    }
    val hiddenSections = appearance.hiddenHomeSections
    val showSummaryChart = appearance.showHomeSummaryChart
    val hasOptionalSections = AppearanceHomeSection.SPOTLIGHT !in hiddenSections ||
        AppearanceHomeSection.QUICK_STATS !in hiddenSections ||
        AppearanceHomeSection.INSIGHTS !in hiddenSections
    LaunchedEffect(
        lifecycleOwner,
        viewModel,
        context,
        startPeriod,
        hiddenSections,
        showSummaryChart
    ) {
        var observedZone = ZoneId.systemDefault()
        var observedDate = LocalDate.now(observedZone)
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch { viewModel.observeWhileVisible(startPeriod, hiddenSections, showSummaryChart) }
            // A calendar rollover can change charts even when no listening rows change.
            observeClockChanges(context.applicationContext).collect {
                val zone = ZoneId.systemDefault()
                val date = LocalDate.now(zone)
                if (date != observedDate || zone != observedZone) {
                    observedDate = date
                    observedZone = zone
                    viewModel.refreshCalendarData()
                }
            }
        }
    }

    // Streak insight cards are dropped for someone who asked not to see streaks, and the
    // section header goes with them when they were the only thing left in it.
    val hideStreaks = me.avinas.tempo.ui.components.LocalHideStreaks.current
    val insights = remember(uiState.insights, hideStreaks) {
        if (hideStreaks) {
            uiState.insights.filterNot {
                it.type == InsightType.STREAK
            }
        } else {
            uiState.insights
        }
    }

    // Gamification state
    val gamificationRepo = viewModel.gamificationRepository
    val userLevelFlow = remember(gamificationRepo) { gamificationRepo.observeUserLevel() }
    val userLevel by userLevelFlow.collectAsStateWithLifecycle(initialValue = null)

    // Level-up detection
    var lastKnownLevel by remember { mutableStateOf(-1) }
    var showLevelUp by remember { mutableStateOf(false) }
    var levelUpLevel by remember { mutableStateOf(0) }
    var levelUpTitle by remember { mutableStateOf("") }

    LaunchedEffect(userLevel?.currentLevel) {
        val currentLevel = userLevel?.currentLevel ?: 0
        if (lastKnownLevel >= 0 && currentLevel > lastKnownLevel) {
            levelUpLevel = currentLevel
            levelUpTitle = userLevel?.title ?: ""
            showLevelUp = true
        }
        if (currentLevel > 0) lastKnownLevel = currentLevel
    }
    // Consent and user-requested overlays take priority over promotional
    // prompts; never stack competing dialogs on the same entry to Home.
    val optionalPromptsAllowed = !analyticsDisclosure.shouldShow &&
        !showTodaysOverview && !(uiState.isGamificationEnabled && showLevelUp)

    val floatingInset = me.avinas.tempo.ui.navigation.LocalFloatingNavigationInset.current
    Box(modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = flags.isRefreshing,
                onRefresh = {
                    scope.launch {
                        viewModel.refresh()
                    }
                },
                modifier = Modifier.fillMaxSize().statusBarsPadding()
            ) {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = PaddingValues(bottom = 16.dp + floatingInset),
                    modifier = Modifier.align(Alignment.TopCenter)
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "header") {
                        HomeAppBar(
                            userName =
                            uiState.userName ?: stringResource(R.string.home_user_default),
                            profileImagePath = uiState.profileImagePath,
                            onProfileClick = onNavigateToProfile,
                            onSettingsClick = onNavigateToSettings,
                            userLevel = userLevel?.currentLevel,
                            levelProgress = userLevel?.levelProgress ?: 0f,
                            levelTitle = userLevel?.title,
                            isGamificationEnabled = uiState.isGamificationEnabled
                        )
                    }

                    if (appearance.nowListening == AppearanceNowListening.INLINE) {
                        item(key = "now_playing") { HomeNowPlaying() }
                    }

                    item(key = "period_selector") {
                        TimePeriodMenu(
                            selectedRange = uiState.selectedTimeRange,
                            onRangeSelected = viewModel::onTimeRangeSelected,
                            availableRanges = listOf(
                                TimeRange.TODAY,
                                TimeRange.THIS_WEEK,
                                TimeRange.THIS_MONTH,
                                TimeRange.THIS_YEAR,
                                TimeRange.ALL_TIME
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }

                    if (!trackingReady && onResumeSetup != null) {
                        item(key = "finish_setup") {
                            FinishSetupCard(
                                onResume = onResumeSetup,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    val state = resolveUiState(
                        snapshot = uiState.takeIf { it.hasData },
                        loading = flags.isLoading && !uiState.hasLoadedTotals,
                        failed = uiState.loadFailed && !flags.isLoading,
                        failure = if (uiState.hasLoadedTotals) {
                            LoadIssue.HOME_SECTIONS
                        } else {
                            LoadIssue.HOME
                        }
                    )
                    screenStateItems(
                        state = state,
                        loadingKey = "loading",
                        errorKey = "load_error",
                        emptyKey = "empty",
                        retry = { scope.launch { viewModel.refresh() } },
                        skeleton = { me.avinas.tempo.ui.components.TempoHomeLoadingSkeleton() },
                        empty = {
                            me.avinas.tempo.ui.components.EmptyState(
                                modifier = Modifier.fillMaxWidth(),
                                timeRange =
                                if (uiState.isNewUser) null else uiState.selectedTimeRange,
                                onCheckSupportedApps = onNavigateToSupportedApps
                            )
                        }
                    )
                    appearance.homeOrder.filter {
                        it !in appearance.hiddenHomeSections
                    }.forEach { section ->
                        when (section) {
                            AppearanceHomeSection.SUMMARY -> if (uiState.hasData) {
                                item(key = "hero") {
                                    val timeString = me.avinas.tempo.ui.stats.displayStatsDuration(
                                        uiState.totalListeningTimeMs
                                    )

                                    val trendDurationsMs =
                                        remember(
                                            uiState.dailyListening,
                                            appearance.showHomeSummaryChart
                                        ) {
                                            if (appearance.showHomeSummaryChart) {
                                                uiState.dailyListening.map { it.totalTimeMs }
                                            } else {
                                                emptyList()
                                            }
                                        }

                                    val dailyLabels =
                                        if (appearance.showHomeSummaryChart) {
                                            uiState.chartLabels
                                        } else {
                                            emptyList()
                                        }

                                    Column(
                                        modifier = Modifier
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        HeroCard(
                                            listeningTime = timeString,
                                            timeChangePercent =
                                            uiState.periodComparison?.timeChangePercent,
                                            trendDurationsMs = trendDurationsMs,
                                            selectedRange = uiState.selectedTimeRange,
                                            dailyLabels = dailyLabels,
                                            dailyAvgMs = uiState.dailyAvgMs,
                                            activeDays = uiState.activeDaysCount,
                                            totalDays = uiState.totalDaysCount,
                                            peakDayMs = uiState.peakDayMs
                                        )
                                    }
                                }
                            }

                            AppearanceHomeSection.SPOTLIGHT -> if (uiState.hasData &&
                                showExtendedInsights
                            ) {
                                item(key = "spotlight") {
                                    val walkthroughController =
                                        LocalWalkthroughController.current
                                    LaunchedEffect(uiState.hasData) {
                                        if (uiState.hasData) {
                                            walkthroughController.checkAndTrigger(
                                                WalkthroughStep.HOME_SPOTLIGHT
                                            )
                                        }
                                    }

                                    val directStoryTimeRange = remember {
                                        SpotlightPeriodFormatter.getDirectStoryTimeRange()
                                    }

                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        SpotlightStoryCard(
                                            onClick = {
                                                walkthroughController.dismiss()
                                                viewModel.onSpotlightViewed()
                                                if (directStoryTimeRange != null) {
                                                    onNavigateToSpotlight(
                                                        directStoryTimeRange,
                                                        false
                                                    )
                                                } else {
                                                    onNavigateToSpotlight(null, false)
                                                }
                                            },
                                            onRingClick = {
                                                walkthroughController.dismiss()
                                                viewModel.onSpotlightViewed()
                                                if (directStoryTimeRange != null) {
                                                    onNavigateToSpotlight(
                                                        directStoryTimeRange,
                                                        true
                                                    )
                                                } else {
                                                    onNavigateToSpotlight(null, true)
                                                }
                                            },
                                            albumArtUrl = uiState.spotlightTopTrack?.albumArtUrl,
                                            storyAvailable = directStoryTimeRange != null,
                                            storyViewed = flags.spotlightStoryViewed,
                                            modifier = Modifier
                                                .onGloballyPositioned { coordinates ->
                                                    walkthroughController.registerTarget(
                                                        WalkthroughStep.HOME_SPOTLIGHT,
                                                        coordinates
                                                    )
                                                }
                                        )
                                    }
                                }
                            }

                            AppearanceHomeSection.QUICK_STATS -> if (uiState.hasData &&
                                showExtendedInsights
                            ) {
                                item(key = "quickstats") {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        QuickStatsRow(
                                            topArtistName = uiState.topArtist?.artist,
                                            topArtistImage = uiState.topArtist?.imageUrl,
                                            topTrackName = uiState.topTrack?.title,
                                            topTrackImage = uiState.topTrack?.albumArtUrl,
                                            topArtistPlayCount = uiState.topArtist?.playCount,
                                            topTrackArtist = uiState.topTrack?.artist,
                                            topTrackPlayCount = uiState.topTrack?.playCount,
                                            onArtistClick = {
                                                val artist = uiState.topArtist
                                                if (artist != null) {
                                                    val id = artist.artistId
                                                    if (id != null && id > 0) {
                                                        onNavigateToArtist("id:$id")
                                                    } else {
                                                        onNavigateToArtist(artist.artist)
                                                    }
                                                }
                                            },
                                            onTrackClick = {
                                                uiState.topTrack?.trackId?.let { trackId ->
                                                    onNavigateToTrack(trackId)
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            AppearanceHomeSection.TODAY -> if (
                                uiState.todayOverview?.totalPlayCount?.let { it > 0 } == true
                            ) {
                                item(key = "todays_listen") {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        TodaysListenWidget(
                                            todayOverview = uiState.todayOverview,
                                            topTrack = uiState.todayTopTrack,
                                            topArtist = uiState.todayTopArtist,
                                            hourlyDistribution = uiState.todayHourlyDistribution,
                                            periodComparison = uiState.todayPeriodComparison,
                                            onTrackClick = {
                                                uiState.todayTopTrack?.trackId?.let { trackId ->
                                                    onNavigateToTrack(trackId)
                                                }
                                            },
                                            onArtistClick = {
                                                val artist = uiState.todayTopArtist
                                                if (artist != null) {
                                                    val id = artist.artistId
                                                    if (id != null && id > 0) {
                                                        onNavigateToArtist("id:$id")
                                                    } else {
                                                        onNavigateToArtist(artist.artist)
                                                    }
                                                }
                                            },
                                            onMoreInsightsClick = { showTodaysOverview = true },
                                            onOpenOverview = { showTodaysOverview = true }
                                        )
                                    }
                                }
                            }

                            AppearanceHomeSection.INSIGHTS -> if (showExtendedInsights &&
                                insights.isNotEmpty()
                            ) {
                                item(key = "insights_header") {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        me.avinas.tempo.ui.components.TempoSectionHeading(
                                            title = stringResource(R.string.home_your_signal),
                                            icon = Icons.Rounded.AutoAwesome,
                                            style = TempoEmblemStyle.DISCOVERY
                                        )
                                    }
                                }
                                item(key = "insights_feed") {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        InsightFeed(
                                            insights = insights,
                                            onNavigateToTrack = onNavigateToTrack,
                                            onNavigateToArtist = onNavigateToArtist
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (uiState.hasData && hasOptionalSections) {
                        item(key = "insights_toggle") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = {
                                    viewModel.setExtendedInsightsVisible(!showExtendedInsights)
                                }) {
                                    Text(
                                        text = stringResource(
                                            if (showExtendedInsights) {
                                                R.string.home_hide_more_insights
                                            } else {
                                                R.string.home_show_more_insights
                                            }
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Rate App Bottom Sheet
        if (flags.showRateAppPopup && optionalPromptsAllowed) {
            RateAppBottomSheet(
                onDismiss = viewModel::onRateAppDismissed,
                onRate = {
                    if (isLaunchingReview) return@RateAppBottomSheet
                    val activity = ReviewUtils.run { context.findActivity() }
                    if (activity == null) {
                        ReviewUtils.openPlayStoreListing(context)
                        viewModel.onRateAppFlowHandled()
                        return@RateAppBottomSheet
                    }
                    // Set the guard BEFORE launching the coroutine so a rapid second tap
                    // is blocked even if the coroutine hasn't begun executing yet.
                    isLaunchingReview = true
                    scope.launch {
                        val launchedInAppReview = ReviewUtils.launchInAppReview(activity)
                        if (!launchedInAppReview) {
                            ReviewUtils.openPlayStoreListing(context)
                        }
                        viewModel.onRateAppFlowHandled()
                        isLaunchingReview = false
                    }
                },
                isSubmitting = isLaunchingReview
            )
        }

        // Share Nudge — gated in the ViewModel; opens the artist share preview
        // (music share card) directly instead of showing a message popup. Never
        // stacks with the rate popup or spotlight reminder.
        if (optionalPromptsAllowed &&
            flags.showShareNudge && flags.shareNudgeArtists.isNotEmpty() &&
            !flags.showRateAppPopup && !flags.showSpotlightReminder
        ) {
            val nudgeRange = flags.shareNudgeTimeRange ?: TimeRange.THIS_WEEK
            StatsShareDialog(
                tab = StatsTab.TOP_ARTISTS,
                timeRange = nudgeRange,
                items = flags.shareNudgeArtists,
                totals = flags.shareNudgeTotals,
                nudgeCaption = stringResource(
                    if (nudgeRange == TimeRange.THIS_MONTH) {
                        R.string.share_nudge_caption_monthly
                    } else {
                        R.string.share_nudge_caption_weekly
                    }
                ),
                nudgeHint = stringResource(R.string.share_nudge_hint),
                onDismiss = viewModel::onShareNudgeDismissed,
                onShared = viewModel::onShareNudgeShared
            )
        }

        // Spotlight Story Reminder Popup
        val reminderType = flags.reminderType
        if (optionalPromptsAllowed && !flags.showRateAppPopup &&
            flags.showSpotlightReminder && reminderType != null
        ) {
            me.avinas.tempo.ui.components.SpotlightReminderPopup(
                type = reminderType,
                timeRange = flags.reminderTimeRange,
                onDismiss = viewModel::dismissSpotlightReminder,
                onViewStory = {
                    // Navigate to Spotlight with the specified time range
                    onNavigateToSpotlight(flags.reminderTimeRange, false)
                    // Dismiss the reminder
                    viewModel.dismissSpotlightReminder()
                }
            )
        }

        // Today Overview Overlay — opened by tapping the Today's Listening widget
        // or its "More insights" link; slides over the home feed until dismissed.
        if (showTodaysOverview && uiState.todayOverview != null) {
            TodaysOverviewOverlay(
                overview = uiState.todayOverview,
                topTracks = uiState.todayTopTracks.ifEmpty { listOfNotNull(uiState.todayTopTrack) },
                topArtists = uiState.todayTopArtists.ifEmpty {
                    listOfNotNull(uiState.todayTopArtist)
                },
                hourlyDistribution = uiState.todayHourlyDistribution,
                periodComparison = uiState.todayPeriodComparison,
                onDismiss = { showTodaysOverview = false },
                onViewAllStats = {
                    showTodaysOverview = false
                    onNavigateToStats()
                },
                onNavigateToTrack = onNavigateToTrack,
                onNavigateToArtist = onNavigateToArtist
            )
        }

        // Level Up Celebration Overlay
        if (uiState.isGamificationEnabled && showLevelUp) {
            LevelUpOverlay(
                newLevel = levelUpLevel,
                title = levelUpTitle,
                onDismiss = { showLevelUp = false }
            )
        }

        // One-time analytics disclosure. Overlapping dialog so it can't be
        // scrolled past or mistaken for feed content.
        if (analyticsDisclosure.shouldShow) {
            AnalyticsDisclosureDialog(
                viewModel = analyticsDisclosureViewModel
            )
        }
    }
}

@Composable
private fun HomeNowPlaying() {
    LiveNowPlayingCard(
        modifier = Modifier.padding(horizontal = 16.dp),
        hideWhenIdle = true
    )
}

@Composable
private fun mapInsightToHabit(insight: InsightCardData): HabitInsightData {
    val (icon, color, gradient) = when (insight.type) {
        InsightType.MOOD -> Triple(
            Icons.Default.Face,
            InsightMood,
            listOf(InsightMood.copy(alpha = 0.4f), InsightMood.copy(alpha = 0.1f))
        )

        InsightType.PEAK_TIME -> Triple(
            Icons.Default.DateRange,
            InsightPeakTime,
            listOf(InsightPeakTime.copy(alpha = 0.4f), InsightPeakTime.copy(alpha = 0.1f))
        )

        InsightType.BINGE -> Triple(
            Icons.Filled.Bolt,
            InsightBinge,
            listOf(InsightBinge.copy(alpha = 0.4f), InsightBinge.copy(alpha = 0.1f))
        )

        InsightType.DISCOVERY -> Triple(
            Icons.Default.Celebration,
            InsightDiscovery,
            listOf(InsightDiscovery.copy(alpha = 0.4f), InsightDiscovery.copy(alpha = 0.1f))
        )

        InsightType.ENERGY -> Triple(
            Icons.Default.Bolt,
            InsightEnergy,
            listOf(InsightEnergy.copy(alpha = 0.4f), InsightEnergy.copy(alpha = 0.1f))
        )

        InsightType.DANCEABILITY -> Triple(
            Icons.Default.Celebration,
            InsightDanceability,
            listOf(InsightDanceability.copy(alpha = 0.4f), InsightDanceability.copy(alpha = 0.1f))
        )

        InsightType.TEMPO -> Triple(
            Icons.Default.Speed,
            InsightTempo,
            listOf(InsightTempo.copy(alpha = 0.4f), InsightTempo.copy(alpha = 0.1f))
        )

        InsightType.ACOUSTICNESS -> Triple(
            Icons.Default.Piano,
            InsightAcousticness,
            listOf(InsightAcousticness.copy(alpha = 0.4f), InsightAcousticness.copy(alpha = 0.1f))
        )

        else -> Triple(
            Icons.Default.DateRange,
            TextTertiary,
            listOf(TextTertiary.copy(alpha = 0.2f), TextTertiary.copy(alpha = 0.1f))
        )
    }

    return HabitInsightData(
        title = insight.title,
        subtitle = insight.description,
        icon = icon,
        iconColor = color,
        iconBgColor = color.copy(alpha = 0.2f),
        gradient = gradient
    )
}
