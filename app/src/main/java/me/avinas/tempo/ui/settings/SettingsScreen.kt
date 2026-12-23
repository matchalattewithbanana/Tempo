package me.avinas.tempo.ui.settings

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import me.avinas.tempo.R
import me.avinas.tempo.data.importexport.BackupRestoreWarning
import me.avinas.tempo.data.importexport.ImportExportResult
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.reset.AppResetState
import me.avinas.tempo.ui.components.TempoSnackbar
import me.avinas.tempo.ui.util.observableLocale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    profileOnly: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val historyQuality by viewModel.historyQuality.collectAsStateWithLifecycle()
    val backupOverview by viewModel.backupOverview.collectAsStateWithLifecycle()
    val runtimeStatus by viewModel.runtimeStatus.collectAsStateWithLifecycle()
    var activeDialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Settings home is intentionally a small category navigator.
    var settingsSection by rememberSaveable {
        mutableStateOf(if (profileOnly) SettingsSection.GENERAL else null)
    }
    var spotifyOpen by rememberSaveable { mutableStateOf(false) }
    var settingsSearch by rememberSaveable { mutableStateOf("") }
    var requestedSettingGroup by rememberSaveable { mutableStateOf<SettingsGroup?>(null) }
    val settingsScrollState = key(settingsSection) { rememberLazyListState() }
    LaunchedEffect(settingsSection, requestedSettingGroup, uiState.analyticsConfigured) {
        val group = requestedSettingGroup
        if (group != null && settingsSection == group.section) {
            // Search targets semantic groups; compute their index only once
            // the current visibility policy is known.
            settingsScrollState.scrollToItem(
                (group.scrollIndexOrNull(uiState.analyticsConfigured) ?: 0) + 1
            )
            requestedSettingGroup = null
        }
    }
    LaunchedEffect(settingsSearch) {
        // Search results and the unfiltered navigator both start at the top.
        settingsScrollState.scrollToItem(0)
    }
    val clearOrClose = {
        when {
            spotifyOpen -> spotifyOpen = false
            profileOnly -> onNavigateBack()
            settingsSection != null -> {
                settingsSection = null
                requestedSettingGroup = null
            }
            settingsSearch.isNotEmpty() -> settingsSearch = ""
            else -> onNavigateBack()
        }
    }
    BackHandler(
        enabled = settingsSection != null || settingsSearch.isNotEmpty(),
        onBack = clearOrClose
    )
    LaunchedEffect(settingsSection, lifecycleOwner, viewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!profileOnly) viewModel.observeRuntimeStatus(settingsSection)
        }
    }
    val versionName = me.avinas.tempo.BuildConfig.VERSION_NAME
    val resetState by viewModel.resetState.collectAsStateWithLifecycle()
    val resetInProgress =
        resetState == AppResetState.Requesting || resetState == AppResetState.Requested
    val snackbarHostState = remember { SnackbarHostState() }

    // Import/Export states
    val importExportProgress by viewModel.importExportProgress.collectAsStateWithLifecycle()
    val importExportResult by viewModel.importExportResult.collectAsStateWithLifecycle()
    val conflictDialogUri by viewModel.showConflictDialog.collectAsStateWithLifecycle()
    val profileImageMessage by viewModel.profileImageMessage.collectAsStateWithLifecycle()
    val analyticsIdResetMessage = stringResource(R.string.settings_analytics_reset_id_done)

    val coverSourceOptions: List<Pair<AlbumArtSource?, String>> =
        listOf(
            null to stringResource(R.string.settings_cover_source_automatic),
            AlbumArtSource.MUSICBRAINZ to "MusicBrainz",
            AlbumArtSource.ITUNES to "Apple Music / iTunes",
            AlbumArtSource.DEEZER to "Deezer"
        )
    val selectedCoverSourceName =
        coverSourceOptions.firstOrNull { it.first == uiState.preferredCoverSource }?.second
            ?: stringResource(R.string.settings_cover_source_automatic)
    val currentLocale = observableLocale().language
    val languages =
        listOf(
            "en" to stringResource(R.string.settings_language_english),
            "fr" to stringResource(R.string.settings_language_french),
            "de" to stringResource(R.string.settings_language_german),
            "hu" to stringResource(R.string.settings_language_hungarian),
            "pt" to stringResource(R.string.settings_language_portuguese),
            "ru" to stringResource(R.string.settings_language_russian)
        )
    val currentLanguageSubtitle =
        languages.firstOrNull { it.first == currentLocale }?.second
            ?: stringResource(R.string.settings_language_english)

    val profileImageLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            uri?.let(viewModel::updateProfileImage)
        }

    // Show result snackbar
    LaunchedEffect(importExportResult) {
        importExportResult?.let { result ->
            when (result) {
                is ImportExportResult.Success -> {
                    val successMessage =
                        buildString {
                            append(
                                resources.getString(
                                    R.string.settings_import_success,
                                    result.totalRecords,
                                    result.imagesCount
                                )
                            )
                            if (result.warnings.isNotEmpty()) {
                                append("\n")
                                append(
                                    result.warnings.joinToString(separator = "\n") { warning ->
                                        resources.getString(
                                            when (warning) {
                                                BackupRestoreWarning.PROFILE_IDENTITY ->
                                                    R.string.backup_restore_warning_profile
                                                BackupRestoreWarning.APPEARANCE ->
                                                    R.string.backup_restore_warning_appearance
                                                BackupRestoreWarning.IMAGE_CACHE ->
                                                    R.string.backup_restore_warning_image_cache
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    snackbarHostState.showSnackbar(successMessage)
                }

                is ImportExportResult.Error -> {
                    snackbarHostState.showSnackbar(
                        result.message
                    )
                }
            }
            viewModel.clearImportExportResult()
        }
    }

    LaunchedEffect(profileImageMessage) {
        profileImageMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearProfileImageMessage()
        }
    }

    // Resetting the analytics id is otherwise invisible — nothing on screen changes — so it
    // needs an acknowledgement or it reads as a tap that did nothing.
    LaunchedEffect(uiState.analyticsIdResetAt) {
        if (uiState.analyticsIdResetAt != null) {
            snackbarHostState.showSnackbar(analyticsIdResetMessage)
            viewModel.clearAnalyticsIdReset()
        }
    }

    LaunchedEffect(resetState) {
        if (resetState == AppResetState.Failed) {
            if (activeDialog == SettingsDialog.CLEAR_DATA) activeDialog = null
            snackbarHostState.showSnackbar(resources.getString(R.string.settings_clear_data_failed))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        text = if (spotifyOpen) {
                            stringResource(R.string.settings_spotify_service_title)
                        } else if (profileOnly) {
                            stringResource(R.string.profile_edit_identity)
                        } else {
                            settingsSection?.let { stringResource(it.titleRes) }
                                ?: stringResource(R.string.settings_title)
                        },
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(onClick = clearOrClose) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) { TempoSnackbar(it) } }
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                if (spotifyOpen) {
                    SpotifyConnectScreen(
                        runtime = runtimeStatus,
                        uiState = uiState,
                        viewModel = viewModel,
                        modifier = Modifier.weight(1f)
                    )
                } else if (settingsSection == null) {
                    SettingsOverview(
                        onSpotify = {
                            settingsSection = SettingsSection.CONNECTIONS
                            spotifyOpen = true
                        },
                        runtime = runtimeStatus,
                        language = currentLanguageSubtitle,
                        version = versionName,
                        backup = backupOverview,
                        lastFmConnected = uiState.isLastFmConnected,
                        query = settingsSearch,
                        onQueryChange = { settingsSearch = it },
                        listState = settingsScrollState,
                        onSectionSelected = {
                            requestedSettingGroup = null
                            settingsSection = it
                        },
                        onSettingSelected = { group ->
                            requestedSettingGroup = group
                            settingsSection = group.section
                        },
                        onNavigate = onNavigate,
                        gamificationEnabled = uiState.isGamificationEnabled,
                        analyticsConfigured = uiState.analyticsConfigured,
                        spotifyConnected = runtimeStatus.spotifyConnected,
                        spotifyAccountLoaded = runtimeStatus.spotifyAccountLoaded,
                        isXiaomiDevice = runtimeStatus.isXiaomiDevice,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    when (settingsSection) {
                        SettingsSection.GENERAL -> GeneralSettingsSection(
                            state = settingsScrollState,
                            uiState = uiState,
                            onRemoveProfileImage = viewModel::removeProfileImage,
                            onToggleDailySummary = viewModel::toggleDailySummary,
                            onToggleWeeklyRecap = viewModel::toggleWeeklyRecap,
                            onToggleDailyChallenges = viewModel::toggleDailyChallenges,
                            onToggleAchievements = viewModel::toggleAchievements,
                            onToggleGamificationEnabled = viewModel::toggleGamificationEnabled,
                            onToggleHideStreaks = viewModel::toggleHideStreaks,
                            currentLanguageSubtitle = currentLanguageSubtitle,
                            onEditName = { activeDialog = SettingsDialog.EDIT_NAME },
                            onPickProfileImage = { profileImageLauncher.launch("image/*") },
                            onSelectLanguage = { activeDialog = SettingsDialog.LANGUAGE },
                            profileOnly = profileOnly,
                            modifier = Modifier.weight(1f)
                        )
                        SettingsSection.TRACKING -> TrackingSettingsSection(
                            state = settingsScrollState,
                            uiState = uiState,
                            onLowBatteryPause = viewModel::togglePauseTrackingOnLowBattery,
                            onMergeVersions = viewModel::toggleMergeAlternateVersions,
                            onToggleFilterPodcasts = viewModel::toggleFilterPodcasts,
                            onToggleFilterAudiobooks = viewModel::toggleFilterAudiobooks,
                            onToggleExtendedAudioAnalysis = viewModel::toggleExtendedAudioAnalysis,
                            onToggleAudioWifiOnly = viewModel::toggleAudioWifiOnly,
                            notificationListenerGranted = runtimeStatus.notificationListenerGranted,
                            spotifyBroadcastEnabled = runtimeStatus.spotifyBroadcastEnabled,
                            onSpotifyBroadcastEnabledChange = viewModel::updateSpotifyBroadcastUi,
                            trackingHeartbeat = runtimeStatus.trackingHeartbeat,
                            trackingStatusCheckedAt = runtimeStatus.trackingStatusCheckedAt,
                            batteryLevel = runtimeStatus.batteryLevel,
                            isXiaomiDevice = runtimeStatus.isXiaomiDevice,
                            autostartState = runtimeStatus.autostartState,
                            onNavigate = onNavigate,
                            modifier = Modifier.weight(1f)
                        )
                        SettingsSection.CONNECTIONS -> ConnectionsSettingsSection(
                            state = settingsScrollState,
                            uiState = uiState,
                            spotifyConnected = runtimeStatus.spotifyConnected,
                            onSpotify = { spotifyOpen = true },
                            batteryLevel = runtimeStatus.batteryLevel,
                            isBatteryCritical = runtimeStatus.isBatteryCritical,

                            onNavigate = onNavigate,
                            modifier = Modifier.weight(1f)
                        )
                        SettingsSection.DATA -> DataSettingsSection(
                            state = settingsScrollState,
                            uiState = uiState,
                            onSetAnalyticsEnabled = viewModel::setAnalyticsEnabled,
                            onResetAnalyticsId = viewModel::resetAnalyticsId,
                            backupOverview = backupOverview,
                            selectedCoverSourceName = selectedCoverSourceName,
                            onNavigate = onNavigate,
                            onOpenHistoryAudit = {
                                activeDialog = SettingsDialog.HISTORY_AUDIT
                                viewModel.scanHistoryQuality()
                            },
                            onSelectCoverSource = { activeDialog = SettingsDialog.COVER_SOURCE },
                            onClearData = { activeDialog = SettingsDialog.CLEAR_DATA },
                            modifier = Modifier.weight(1f)
                        )
                        SettingsSection.ABOUT -> AboutSettingsSection(
                            state = settingsScrollState,
                            versionName = versionName,
                            onNavigate = onNavigate,
                            modifier = Modifier.weight(1f)
                        )
                        null -> Unit
                    }
                }
            }
        }
    }

    SettingsDialogs(
        activeDialog = activeDialog,
        onDismissLocalDialog = { activeDialog = null },
        uiState = uiState,
        historyQuality = historyQuality,
        languages = languages,
        currentLocale = currentLocale,
        coverSourceOptions = coverSourceOptions,
        importExportProgress = importExportProgress,
        conflictDialogUri = conflictDialogUri,
        resetInProgress = resetInProgress,
        viewModel = viewModel
    )
}
