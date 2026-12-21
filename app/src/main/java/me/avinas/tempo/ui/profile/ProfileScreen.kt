package me.avinas.tempo.ui.profile

/**
 * Profile screen displaying listener level, listening statistics,
 * daily challenges, and earned badges.
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.repository.observeClockChanges
import me.avinas.tempo.ui.appearance.AppearanceProfileTab
import me.avinas.tempo.ui.components.BadgeShareCard
import me.avinas.tempo.ui.components.LiveNowPlayingCard
import me.avinas.tempo.ui.components.MilestoneShareCard
import me.avinas.tempo.ui.components.SharePreviewDialog
import me.avinas.tempo.ui.components.ShareSnapshot
import me.avinas.tempo.ui.components.SnapshotShareDialog
import me.avinas.tempo.ui.components.TempoWidthClass
import me.avinas.tempo.ui.components.tempoAdaptiveLayout
import me.avinas.tempo.ui.state.LoadIssue
import me.avinas.tempo.ui.state.ScreenStateNotice
import me.avinas.tempo.ui.state.UiState
import me.avinas.tempo.ui.state.resolveUiState
import me.avinas.tempo.ui.theme.LocalTempoAppearance

// Widest the scrolling content ever gets — expanded widths (tablets, landscape,
// foldables) keep a readable measure instead of stretching cards edge to edge.
private val ProfileMaxContentWidth = 660.dp

// ──────────────────────────────────────────────────────────────
// Main Profile Screen
// ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onEditProfile: () -> Unit = onNavigateToSettings
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val applicationContext = LocalContext.current.applicationContext
    LaunchedEffect(lifecycle, viewModel, applicationContext) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            kotlinx.coroutines.coroutineScope {
                launch { viewModel.observeWhileVisible() }
                launch { viewModel.observeChallenges(applicationContext) }
            }
        }
    }
    val scope = rememberCoroutineScope()
    val appearance = LocalTempoAppearance.current
    var tabOverride by rememberSaveable { mutableStateOf<Int?>(null) }
    val selectedTab =
        tabOverride ?: if (appearance.profileTab == AppearanceProfileTab.BADGES) 1 else 0
    var showProfileShare by rememberSaveable { mutableStateOf(false) }
    var includeIdentity by rememberSaveable { mutableStateOf(false) }
    var shareChallenge by remember { mutableStateOf<DailyChallenge?>(null) }
    var selectedBadge by remember { mutableStateOf<Badge?>(null) }
    var shareBadgeTarget by remember { mutableStateOf<Badge?>(null) }
    var showMilestoneShare by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val hideStreaks = me.avinas.tempo.ui.components.LocalHideStreaks.current
    var streakNow by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(lifecycle, applicationContext, hideStreaks) {
        if (!hideStreaks) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                observeClockChanges(applicationContext, everyMinute = true).collect {
                    streakNow = Instant.now()
                }
            }
        }
    }
    val streak = if (hideStreaks) {
        ProfileStreakStatus()
    } else {
        ProfileStreakStatus.at(
            uiState.userLevel,
            streakNow,
            uiState.streakAnchorZone ?: ZoneId.systemDefault()
        )
    }
    val streakMinutes = streak.minutesUntilExpiry

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptiveLayout = remember(maxWidth.value) { tempoAdaptiveLayout(maxWidth.value) }
            val compact = maxWidth < 380.dp
            val expanded = adaptiveLayout.widthClass != TempoWidthClass.COMPACT
            val sidePadding = adaptiveLayout.contentMarginDp.dp
            val contentModifier =
                Modifier
                    .then(
                        if (expanded) Modifier.widthIn(max = ProfileMaxContentWidth) else Modifier
                    )
                    .fillMaxWidth()
                    .padding(horizontal = sidePadding)
            val badgeColumns =
                when {
                    maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.8f -> 1
                    LocalDensity.current.fontScale >= 1.3f || maxWidth < 400.dp -> 2
                    adaptiveLayout.widthClass == TempoWidthClass.COMPACT ||
                        adaptiveLayout.widthClass == TempoWidthClass.MEDIUM -> 3
                    else -> 4
                }
            val filteredBadges = uiState.filteredBadges
            val groupedBadges = remember(filteredBadges) { filteredBadges.groupBy { it.category } }
            val tabs = listOf(
                stringResource(R.string.profile_challenges),
                stringResource(R.string.profile_badges)
            )
            val heroTopClearance =
                WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp
            val bottomClearance =
                WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 24.dp

            val hasLoadProblem = uiState.problems.any { it != ProfileProblem.ACKNOWLEDGEMENT }
            val profileState = resolveUiState(
                snapshot = uiState.takeUnless { it.isLoading || hasLoadProblem && !it.levelLoaded },
                loading = uiState.isLoading || uiState.isRefreshing,
                failed = hasLoadProblem,
                failure = LoadIssue.PROFILE,
                partial = LoadIssue.PROFILE
            )
            Box(modifier = Modifier.fillMaxSize()) {
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { scope.launch { viewModel.refresh() } },
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (profileState == UiState.Loading) {
                        ProfileLoadingSkeleton(
                            compact = compact,
                            contentModifier = Modifier.align(
                                Alignment.TopCenter
                            ).then(contentModifier),
                            heroTopClearance = heroTopClearance
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = bottomClearance),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            item(key = "hero") {
                                Column(
                                    modifier = contentModifier,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Spacer(modifier = Modifier.height(heroTopClearance))
                                    if (profileState is UiState.Error ||
                                        profileState is UiState.Partial
                                    ) {
                                        ScreenStateNotice(
                                            message = LoadIssue.PROFILE.message,
                                            retry = { scope.launch { viewModel.refresh() } }
                                        )
                                    }
                                    if (uiState.levelLoaded) {
                                        HeroProfileSection(
                                            userLevel = uiState.userLevel,
                                            userTitle = uiState.userTitle,
                                            userName = uiState.userName,
                                            profileImagePath = uiState.profileImagePath,
                                            compact = compact,
                                            onEditProfile = onEditProfile
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }

                            item(key = "stats_tabs") {
                                Column(
                                    modifier = contentModifier,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (appearance.showProfileStreakWarning &&
                                        streakMinutes != null
                                    ) {
                                        StreakRiskBanner(
                                            minutesRemaining = streakMinutes
                                        )
                                    }

                                    if (appearance.showProfileProgress && uiState.levelLoaded &&
                                        !hideStreaks
                                    ) {
                                        MasterStatMasthead(
                                            userLevel = uiState.userLevel,
                                            currentStreak = streak.days,
                                            streakAtRisk = streakMinutes != null,
                                            hideStreaks = hideStreaks
                                        )
                                    }

                                    TabSwitcher(
                                        tabs = tabs,
                                        selectedTab = selectedTab,
                                        onTabSelected = { tabOverride = it }
                                    )
                                }
                            }

                            if (selectedTab == 0) {
                                if (uiState.challenges.isNotEmpty()) {
                                    challengesSection(
                                        challenges = uiState.challenges,
                                        totalXpAvailable = uiState.challengeXpTotal,
                                        onShareChallenge = { shareChallenge = it },
                                        contentModifier = contentModifier
                                    )
                                } else if (uiState.challengesLoaded &&
                                    ProfileProblem.CHALLENGE_REFRESH !in uiState.problems
                                ) {
                                    item(key = "empty_challenges") {
                                        Column(modifier = contentModifier) {
                                            Spacer(modifier = Modifier.height(24.dp))
                                            EmptyChallengesState()
                                        }
                                    }
                                }
                            } else if (uiState.badgesLoaded) {
                                badgeSection(
                                    filteredBadges = filteredBadges,
                                    categories = uiState.categories,
                                    selectedCategory = uiState.selectedCategory,
                                    onCategorySelected = viewModel::onCategorySelected,
                                    onBadgeClick = { badge ->
                                        selectedBadge = badge
                                    },
                                    contentModifier = contentModifier,
                                    badgeColumns = badgeColumns,
                                    groupedBadges = groupedBadges
                                )
                            }
                            if (appearance.showProfileNowPlaying) {
                                item(key = "now_playing") {
                                    Box(modifier = contentModifier) {
                                        LiveNowPlayingCard()
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }
                        }
                    }
                }

                TopAppBar(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    title = { Text(stringResource(R.string.settings_profile)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back)
                            )
                        }
                    },
                    actions = {
                        if (uiState.levelLoaded) {
                            IconButton(onClick = {
                                includeIdentity = false
                                showProfileShare = true
                            }) {
                                Icon(
                                    painterResource(R.drawable.material_symbol_share),
                                    contentDescription = stringResource(R.string.share_profile)
                                )
                            }
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(
                                painterResource(R.drawable.material_symbol_settings),
                                contentDescription = stringResource(R.string.settings_title)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            }

            if (!showProfileShare && shareChallenge == null && selectedBadge == null &&
                shareBadgeTarget == null && uiState.showLevelUpCelebration
            ) {
                LevelUpCelebrationOverlay(
                    level = uiState.userLevel.currentLevel,
                    title = uiState.userTitle,
                    userName = uiState.userName,
                    profileImagePath = uiState.profileImagePath,
                    totalXp = uiState.userLevel.totalXp,
                    currentStreak = uiState.userLevel.currentStreak,
                    onDismiss = viewModel::dismissLevelUpCelebration,
                    onShareMilestone = { showMilestoneShare = true }
                )
            }

            if (!showProfileShare && shareChallenge == null && selectedBadge == null &&
                uiState.unacknowledgedBadges.isNotEmpty() &&
                (!uiState.showLevelUpCelebration || shareBadgeTarget != null)
            ) {
                BadgeCelebrationOverlay(
                    badges = uiState.unacknowledgedBadges,
                    userName = uiState.userName,
                    profileImagePath = uiState.profileImagePath,
                    onDismiss = {
                        viewModel.acknowledgeBadges(uiState.unacknowledgedBadges.map { it.badgeId })
                    },
                    onShareBadge = { badgeToShare -> shareBadgeTarget = badgeToShare },
                    acknowledging = uiState.acknowledgingBadges,
                    acknowledgementFailed = ProfileProblem.ACKNOWLEDGEMENT in uiState.problems
                )
            }

            if (selectedBadge != null) {
                val badge = selectedBadge!!
                val liveBadge =
                    uiState.allBadges.firstOrNull { it.badgeId == badge.badgeId } ?: badge
                BadgeDetailsOverlay(
                    badge = liveBadge,
                    onDismiss = {
                        selectedBadge = null
                    },
                    onShareBadge = { badgeToShare -> shareBadgeTarget = badgeToShare }
                )
            }

            if (showProfileShare && uiState.levelLoaded) {
                val level =
                    stringResource(R.string.stats_period_number, uiState.userLevel.currentLevel)
                SnapshotShareDialog(
                    snapshot = ShareSnapshot(
                        title = if (includeIdentity) {
                            uiState.userName
                        } else {
                            stringResource(R.string.share_profile_title)
                        },
                        subtitle = uiState.userTitle,
                        artUrl = uiState.profileImagePath.takeIf { includeIdentity },
                        metrics = buildList {
                            add(stringResource(R.string.share_profile_level_label) to level)
                            if (uiState.badgesLoaded) {
                                add(
                                    stringResource(R.string.profile_badges) to
                                        stringResource(
                                            R.string.stats_period_number,
                                            uiState.earnedCount
                                        )
                                )
                            }
                        }
                    ),
                    onDismiss = { showProfileShare = false },
                    settings = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            Checkbox(checked = includeIdentity, onCheckedChange = {
                                includeIdentity =
                                    it
                            })
                            Text(stringResource(R.string.share_profile_include_identity))
                        }
                    }
                )
            }

            shareChallenge?.let { challenge ->
                SnapshotShareDialog(
                    snapshot = ShareSnapshot(
                        title = challenge.title.withoutLeadingEmoji(),
                        subtitle = stringResource(R.string.share_challenge_completed),
                        metrics = listOf(
                            stringResource(R.string.share_challenge_reward) to
                                stringResource(R.string.share_challenge_xp, challenge.xpReward)
                        )
                    ),
                    onDismiss = { shareChallenge = null }
                )
            }

            val badgeToShare = shareBadgeTarget
            if (badgeToShare != null) {
                SharePreviewDialog(
                    onDismiss = { shareBadgeTarget = null },
                    text = listOf(
                        badgeToShare.name,
                        badgeToShare.description,
                        badgeToShare.starLabel
                    ).joinToString("\n")
                ) { theme ->
                    BadgeShareCard(
                        badge = badgeToShare,
                        userName = uiState.userName,
                        profileImagePath = uiState.profileImagePath,
                        theme = theme
                    )
                }
            } else if (showMilestoneShare) {
                SharePreviewDialog(
                    onDismiss = { showMilestoneShare = false },
                    text = listOf(
                        uiState.userTitle,
                        stringResource(R.string.share_profile_level, uiState.userLevel.currentLevel)
                    )
                        .joinToString("\n")
                ) { theme ->
                    MilestoneShareCard(
                        level = uiState.userLevel.currentLevel,
                        title = uiState.userTitle,
                        userName = uiState.userName,
                        profileImagePath = uiState.profileImagePath,
                        totalXp = uiState.userLevel.totalXp,
                        streak = if (hideStreaks) 0 else uiState.userLevel.currentStreak,
                        theme = theme
                    )
                }
            }
        }
    }
}
