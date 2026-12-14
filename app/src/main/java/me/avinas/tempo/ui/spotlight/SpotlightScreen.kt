@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.spotlight

import me.avinas.tempo.ui.util.observableLocale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.ui.components.*
import me.avinas.tempo.ui.navigation.Screen
import me.avinas.tempo.ui.theme.*

@Composable
fun SpotlightScreen(
    navController: NavController,
    viewModel: SpotlightViewModel = hiltViewModel(),
    initialTimeRange: TimeRange? = null,
    directLaunch: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.observeWhileVisible()
        }
    }
    val context = LocalContext.current

    // For direct launches, show the story overlay immediately so the
    // dashboard never flashes underneath before the story is ready to play.
    var showStory by remember { mutableStateOf(directLaunch) }

    // Apply initial time range if provided (e.g., from reminder)
    LaunchedEffect(initialTimeRange) {
        if (initialTimeRange != null && initialTimeRange != uiState.selectedTimeRange) {
            viewModel.onTimeRangeSelected(initialTimeRange)
        }
    }

    // Direct launch fallback: if the story can't be played (locked or no data),
    // dismiss the overlay to reveal the dashboard instead of being stuck on a spinner.
    LaunchedEffect(directLaunch, uiState.storyLoading, uiState.isStoryLocked, uiState.storyPages.isEmpty()) {
        if (!directLaunch) return@LaunchedEffect
        if (uiState.storyLoading) return@LaunchedEffect
        if (uiState.isStoryLocked || uiState.storyPages.isEmpty()) {
            showStory = false
        }
    }

    val onShareCard: (SpotlightCardData) -> Unit = { card ->
        val snapshot = when (card) {
            is SpotlightCardData.CosmicClock -> card.copy(hourlyLevels = ArrayList(card.hourlyLevels))
            else -> card
        }
        navController.navigate(Screen.ShareCanvas.createRoute(card.id, uiState.selectedTimeRange))
        navController.currentBackStackEntry?.savedStateHandle?.set("shareCardSnapshot", snapshot)
    }

    val periodLabel = remember(uiState.selectedTimeRange) {
        SpotlightPeriodFormatter.periodLabel(uiState.selectedTimeRange)
    }

    val storyButtonText = remember(uiState.selectedTimeRange) {
        SpotlightPeriodFormatter.viewStoryText(context, uiState.selectedTimeRange)
    }

    // Lead artwork thumbnail URL for the story ring preview
    val leadArtUrl: String? = remember(uiState.cards, uiState.storyPages) {
        val storyArt: String? = uiState.storyPages.firstNotNullOfOrNull { page ->
            when (page) {
                is SpotlightStoryPage.TopSongs -> page.topSongImageUrl?.takeIf { it.isNotBlank() }
                is SpotlightStoryPage.TopTrackSetup -> page.topSongImageUrl?.takeIf { it.isNotBlank() }
                is SpotlightStoryPage.TopAlbum -> page.albumArtUrl?.takeIf { it.isNotBlank() }
                is SpotlightStoryPage.TopArtist -> page.topArtistImageUrl?.takeIf { it.isNotBlank() }
                is SpotlightStoryPage.Conclusion -> page.topSongs.firstOrNull()?.imageUrl?.takeIf { it.isNotBlank() }
                    ?: page.topArtists.firstOrNull()?.imageUrl?.takeIf { it.isNotBlank() }
                else -> null
            }
        }
        storyArt ?: uiState.cards.firstNotNullOfOrNull { card ->
            when (card) {
                is SpotlightCardData.ForgottenFavorite -> card.albumArtUrl?.takeIf { it.isNotBlank() }
                is SpotlightCardData.NewObsession -> card.artistImageUrl?.takeIf { it.isNotBlank() }
                is SpotlightCardData.EarlyAdopter -> card.artistImageUrl?.takeIf { it.isNotBlank() }
                is SpotlightCardData.ArtistLoyalty -> card.artistImageUrl?.takeIf { it.isNotBlank() }
                else -> null
            }
        }
    }

    // Root AppNavigation already renders the selected Appearance backdrop.
    Box(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    SpotlightTopBar(
                        periodLabel = periodLabel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                },
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        TimePeriodSelector(
                            selectedRange = uiState.selectedTimeRange,
                            onRangeSelected = viewModel::onTimeRangeSelected,
                            availableRanges = listOf(
                                TimeRange.THIS_WEEK,
                                TimeRange.THIS_MONTH,
                                TimeRange.THIS_YEAR,
                                TimeRange.ALL_TIME
                            ),
                            modifier = Modifier
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(horizontal = TempoSpacing.large)
                                .padding(
                                    top = TempoSpacing.small,
                                    bottom = TempoSpacing.large
                                )
                        )
                    }
                }
            ) { paddingValues ->
                when {
                    uiState.isLoading -> {
                        SpotlightLoadingView(
                            periodLabel = periodLabel,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues)
                        )
                    }

                    uiState.cards.isEmpty() -> {
                        SpotlightEmptyView(
                            periodLabel = periodLabel,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues)
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues)
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(
                                top = TempoSpacing.tiny,
                                bottom = TempoSpacing.large
                            )
                        ) {
                            // Spotlight Story Hero Card
                            item(key = "story_hero") {
                                AnimatedVisibility(
                                    visible = true,
                                    enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
                                            slideInVertically(
                                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>(),
                                                initialOffsetY = { 20 },
                                            )
                                ) {
                                    SpotlightStoryHeroCard(
                                        onClick = {
                                            if (!uiState.isStoryLocked) {
                                                showStory = true
                                            }
                                        },
                                        buttonText = storyButtonText,
                                        isLocked = uiState.isStoryLocked,
                                        lockMessage = uiState.storyLockMessage,
                                        leadArtUrl = leadArtUrl,
                                        storyLoading = uiState.storyLoading
                                    )
                                }
                            }

                            // Generative Visual Cards Feed
                            items(
                                items = uiState.cards,
                                key = { card -> card.id },
                                contentType = { card -> card::class }
                            ) { card ->
                                AnimatedVisibility(
                                    visible = true,
                                    enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
                                            slideInVertically(
                                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>(),
                                                initialOffsetY = { 40 },
                                            )
                                ) {
                                    when (card) {
                                        is SpotlightCardData.CosmicClock -> DashboardCosmicClockCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.WeekendWarrior -> DashboardWeekendWarriorCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.ForgottenFavorite -> DashboardForgottenFavoriteCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.DeepDive -> DashboardDeepDiveCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.NewObsession -> DashboardNewObsessionCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.EarlyAdopter -> DashboardEarlyAdopterCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.ListeningPeak -> DashboardListeningPeakCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.ArtistLoyalty -> DashboardArtistLoyaltyCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                        is SpotlightCardData.Discovery -> DashboardDiscoveryCard(
                                            data = card,
                                            onShareClick = { onShareCard(card) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Fullscreen Story Overlay
            // Trigger analytics once when story playback starts.
            val storyPlaying = showStory && !uiState.storyLoading && uiState.storyPages.isNotEmpty()
            LaunchedEffect(storyPlaying) {
                if (storyPlaying) viewModel.trackStoryOpened()
            }
            AnimatedVisibility(
                visible = showStory,
                enter = fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()),
                exit = fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>())
            ) {
                if (uiState.storyLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.94f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(16.dp),
                            contentAlignment = Alignment.TopEnd
                        ) {
                            FrostedIconButton(
                                icon = Icons.Default.Close,
                                contentDescription = "Close",
                                onClick = { showStory = false }
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        ) {
                            CircularProgressIndicator(
                                color = TempoPrimary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = stringResource(R.string.spotlight_preparing),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = TextPrimary
                            )
                        }
                    }
                } else {
                    // The streak page is generated with the rest of the story; it is dropped here
                    // rather than at generation so turning the setting off needs no regeneration.
                    val storyPages =
                        if (me.avinas.tempo.ui.components.LocalHideStreaks.current) {
                            uiState.storyPages.filterNot { it is SpotlightStoryPage.ListeningStreak }
                        } else {
                            uiState.storyPages
                        }
                    SpotlightStoryScreen(
                        storyPages = storyPages,
                        onClose = { showStory = false }
                    )
                }
            }
        }
    }
}

/**
 * Top bar with back button, screen title, and the selected period pill.
 */
@Composable
private fun SpotlightTopBar(
    periodLabel: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            FrostedIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.details_action_back),
                onClick = onNavigateBack
            )

            Spacer(modifier = Modifier.width(14.dp))

            Text(
                text = stringResource(R.string.spotlight_title),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = (-0.5).sp
                ),
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Active Period Pill Chip
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(GlassFrostMedium)
                .border(0.8.dp, GlassBorderSoft, CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = periodLabel.uppercase(observableLocale()),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                ),
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

/**
 * Header card linking to the fullscreen Spotlight story.
 */
@Composable
fun SpotlightStoryHeroCard(
    onClick: () -> Unit,
    buttonText: String,
    isLocked: Boolean,
    lockMessage: String,
    leadArtUrl: String?,
    storyLoading: Boolean,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    // One coherent M3 surface replaces the fixed dark/gradient stack.
    // It adapts to Light, Dark, OLED and user-defined accent palettes.
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = if (isLocked) scheme.surfaceContainerLow else scheme.tertiaryContainer,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "spotlightStoryContainer",
    )
    val foreground by androidx.compose.animation.animateColorAsState(
        targetValue = if (isLocked) scheme.onSurface else scheme.onTertiaryContainer,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "spotlightStoryForeground",
    )
    Surface(
        onClick = onClick,
        enabled = !isLocked && !storyLoading,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraExtraLarge,
        color = container,
        contentColor = foreground,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 92.dp)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // The irregular shape belongs to this decorative glyph, never to
            // the text container; artwork keeps a predictable crop.
            val avatarShape = if (!leadArtUrl.isNullOrBlank() && !isLocked) {
                MaterialTheme.shapes.medium
            } else {
                MaterialShapes.Cookie9Sided.toShape()
            }
            Box(
                modifier = Modifier.size(56.dp).clip(avatarShape)
                    .background(if (isLocked) scheme.surfaceContainerHigh else scheme.tertiary),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLocked -> Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                    !leadArtUrl.isNullOrBlank() -> CachedAsyncImage(
                        imageUrl = leadArtUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = scheme.onTertiary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (isLocked) stringResource(R.string.spotlight_story_locked_title) else buttonText,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = foreground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        isLocked -> lockMessage.ifBlank {
                            stringResource(R.string.spotlight_story_locked_hint)
                        }
                        storyLoading -> stringResource(R.string.spotlight_story_loading_hint)
                        else -> stringResource(R.string.spotlight_story_play_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = foreground.copy(alpha = 0.84f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isLocked) {
                Box(
                    modifier = Modifier.size(42.dp)
                        .clip(CircleShape)
                        .background(scheme.tertiary),
                    contentAlignment = Alignment.Center,
                ) {
                    if (storyLoading) {
                        androidx.compose.material3.CircularWavyProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = scheme.onTertiary,
                        )
                    } else {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = scheme.onTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Loading indicator shown while analytical cards are generated.
 */
@Composable
private fun SpotlightLoadingView(
    periodLabel: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Analyzing $periodLabel…",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Building your personalized music cards and story",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Empty state shown when no listening data exists for the selected period.
 */
@Composable
private fun SpotlightEmptyView(
    periodLabel: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "No Insights for $periodLabel",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Keep listening to your favorite tracks or switch time periods below to see your music visualized.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

/**
 * Backward compatibility wrapper for [SpotlightStoryHeroCard].
 */
@Composable
fun SpotlightStoryButton(
    onClick: () -> Unit,
    buttonText: String,
    isLocked: Boolean = false,
    lockMessage: String = ""
) {
    SpotlightStoryHeroCard(
        onClick = onClick,
        buttonText = buttonText,
        isLocked = isLocked,
        lockMessage = lockMessage,
        leadArtUrl = null,
        storyLoading = false
    )
}
