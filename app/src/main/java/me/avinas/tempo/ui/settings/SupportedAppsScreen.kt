package me.avinas.tempo.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.avinas.tempo.R
import me.avinas.tempo.data.preferences.TrackingRulesPreferences
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsHeader
import me.avinas.tempo.designsystem.TempoSettingsSectionHeader
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator
import me.avinas.tempo.ui.components.tempoTileSwatch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SupportedAppsScreen(
    onNavigateBack: () -> Unit,
    viewModel: AppPreferenceViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val trackingRules = remember(context) { TrackingRulesPreferences(context.applicationContext) }

    var showAddAppDialog by remember { mutableStateOf(false) }
    var showMinPlayDialog by rememberSaveable { mutableStateOf(false) }
    var showDefaultMaxDialog by rememberSaveable { mutableStateOf(false) }
    var showContentOverridesDialog by remember { mutableStateOf(false) }
    var durationPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var rulesRevision by remember { mutableIntStateOf(0) }

    // Reading the duration SharedPreferences is cheap; revision makes summaries refresh
    // immediately after a duration dialog saves a new rule. Content overrides are observed
    // directly from Room through the ViewModel.
    val minimumPlayDurationMs = remember(rulesRevision) { trackingRules.minimumPlayDurationMs }
    val defaultMaxMusicDurationMs =
        remember(rulesRevision) { trackingRules.defaultMaxMusicDurationMs }
    val trackUnrecognizedApps = remember(rulesRevision) { trackingRules.trackUnrecognizedApps }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var lastDisplayedQuery by rememberSaveable { mutableStateOf(uiState.searchQuery) }
    LaunchedEffect(uiState.searchQuery, uiState.isLoading) {
        if (!uiState.isLoading && uiState.searchQuery != lastDisplayedQuery) {
            listState.scrollToItem(0)
            lastDisplayedQuery = uiState.searchQuery
        }
    }
    val overrideCount = uiState.contentOverrides.size

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_manage_apps),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showAddAppDialog = true }) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.settings_add_player),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        // AppNavigation supplies the Appearance backdrop; avoid duplicate overdraw.
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
            ) {
                // Persistent, native Material search avoids rebuilding a nested
                // glass card every keystroke. Search results update off-main.
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        placeholder = {
                            Text(
                                stringResource(R.string.settings_search_apps_on_this_device),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.material_symbol_search),
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(
                                            R.string.stats_search_clear
                                        )
                                    )
                                }
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor =
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge
                    )
                }
                // Only a narrow indicator changes while text is being filtered;
                // never replace the entire list with a spinner on each keystroke.
                Box(Modifier.fillMaxWidth().height(3.dp)) {
                    if (uiState.searchQuery != searchQuery.trim() && !uiState.isLoading) {
                        TempoLinearLoadingIndicator(Modifier.fillMaxSize())
                    }
                }
                if (uiState.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularLoadingIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = TempoSpacing.large,
                            end = TempoSpacing.large,
                            bottom = padding.calculateBottomPadding() + TempoSpacing.section
                        ),
                        verticalArrangement = Arrangement.spacedBy(TempoSpacing.small)
                    ) {
                        if (uiState.searchQuery.isBlank()) {
                            item(key = "header_tracking_rules") {
                                val category = SettingsSection.TRACKING
                                val swatch = tempoTileSwatch(category.tone)
                                TempoSettingsHeader(
                                    title = stringResource(R.string.settings_manage_apps),
                                    subtitle = stringResource(R.string.settings_manage_apps_desc),
                                    icon = category.icon,
                                    container = swatch.iconContainer,
                                    foreground = swatch.foreground
                                )
                                AppsHeading(stringResource(R.string.tracking_rules_section))
                            }
                            item(key = "tracking_rules") {
                                TrackingRulesCard(
                                    minimumPlayDurationMs = minimumPlayDurationMs,
                                    defaultMaxMusicDurationMs = defaultMaxMusicDurationMs,
                                    overrideCount = overrideCount,
                                    trackUnrecognizedApps = trackUnrecognizedApps,
                                    onMinimumPlayClick = { showMinPlayDialog = true },
                                    onDefaultMaxClick = { showDefaultMaxDialog = true },
                                    onOverridesClick = { showContentOverridesDialog = true },
                                    onTrackUnrecognizedChange = { enabled ->
                                        trackingRules.trackUnrecognizedApps = enabled
                                        rulesRevision++
                                    }
                                )
                            }
                        }

                        // Apps Tempo heard but refused to track. This is what makes the
                        // allowlist liveable: an unlisted player shows up here with a one-tap
                        // Allow instead of silently going untracked.
                        if (uiState.detectedApps.isNotEmpty()) {
                            item(key = "header_detected_apps") {
                                AppsHeading(stringResource(R.string.settings_apps_detected))
                            }
                            item(key = "detected_apps_help") {
                                Text(
                                    text = stringResource(
                                        R.string.settings_unrecognized_apps_description
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                            item(key = "list_detected_apps") {
                                TempoSettingsGroup {
                                    uiState.detectedApps.forEach { app ->
                                        DetectedAppItem(
                                            app = app,
                                            onAllow = {
                                                viewModel.allowDetectedApp(app.packageName)
                                            },
                                            onBlock = { viewModel.blockApp(app.packageName) }
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.preinstalledApps.isNotEmpty()) {
                            item(key = "header_music_apps") {
                                AppsHeading(stringResource(R.string.settings_apps_music))
                            }
                            item(key = "list_music_apps") {
                                TempoSettingsGroup {
                                    uiState.preinstalledApps.forEach { app ->
                                        AppPreferenceItem(
                                            app = app,
                                            onToggle = { enabled ->
                                                viewModel.toggleAppEnabled(
                                                    app.packageName,
                                                    enabled
                                                )
                                            },
                                            onBlock = { viewModel.blockApp(app.packageName) },
                                            onDurationClick = {
                                                durationPackage =
                                                    app.packageName
                                            },
                                            durationSummary = appDurationSummary(
                                                trackingRules,
                                                app.packageName
                                            ),
                                            isInstalled =
                                            app.packageName in uiState.installedPackageNames
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.userAddedApps.isNotEmpty()) {
                            item(key = "header_user_apps") {
                                AppsHeading(stringResource(R.string.settings_apps_your))
                            }
                            item(key = "list_user_apps") {
                                TempoSettingsGroup {
                                    uiState.userAddedApps.forEach { app ->
                                        AppPreferenceItem(
                                            app = app,
                                            onToggle = { enabled ->
                                                viewModel.toggleAppEnabled(
                                                    app.packageName,
                                                    enabled
                                                )
                                            },
                                            onRemove = { viewModel.removeApp(app.packageName) },
                                            onDurationClick = {
                                                durationPackage =
                                                    app.packageName
                                            },
                                            durationSummary = appDurationSummary(
                                                trackingRules,
                                                app.packageName
                                            ),
                                            isUserAdded = true,
                                            isInstalled =
                                            app.packageName in uiState.installedPackageNames
                                        )
                                    }
                                }
                            }
                        }

                        // Search now reaches every installed app, including ones Tempo has no
                        // record of. Previously the query only filtered the curated lists, so
                        // searching for the app you actually needed to act on returned nothing.
                        if (uiState.searchQuery.isNotBlank() &&
                            uiState.searchResults.isNotEmpty()
                        ) {
                            item(key = "header_search_results") {
                                AppsHeading(stringResource(R.string.settings_apps_other))
                            }
                            item(key = "search_results_help") {
                                Text(
                                    text = stringResource(
                                        R.string.settings_untracked_apps_description
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                            items(uiState.searchResults, key = {
                                "search_" + it.packageName
                            }) { app ->
                                TempoSettingsGroup {
                                    AllowableAppItem(
                                        app = app,
                                        onAllow = { viewModel.allowApp(app.packageName) },
                                        onBlock = { viewModel.blockApp(app.packageName) }
                                    )
                                }
                            }
                        }

                        if (uiState.blockedApps.isNotEmpty()) {
                            item(key = "header_blocked_apps") {
                                AppsHeading(stringResource(R.string.settings_apps_blocked))
                            }
                            item(key = "list_blocked_apps") {
                                TempoSettingsGroup {
                                    uiState.blockedApps.forEach { app ->
                                        BlockedAppItem(
                                            app = app,
                                            onUnblock = {
                                                viewModel.unblockApp(app.packageName)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Voice notes, dialers and recorders. These are rejected in code and
                        // deliberately have no toggle: offering "Block" would imply tracking is
                        // an option, and the reason users could not find Viber or Signal here at
                        // all was that code-only lists never rendered.
                        if (uiState.neverTrackedApps.isNotEmpty()) {
                            item(key = "header_never_tracked") {
                                AppsHeading(stringResource(R.string.settings_apps_unsupported))
                            }
                            item(key = "never_tracked_help") {
                                Text(
                                    text = stringResource(
                                        R.string.settings_excluded_apps_description
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                            item(key = "list_never_tracked") {
                                TempoSettingsGroup {
                                    uiState.neverTrackedApps.forEach { app ->
                                        NeverTrackedAppItem(
                                            app = app
                                        )
                                    }
                                }
                            }
                        }

                        if (
                            uiState.preinstalledApps.isEmpty() &&
                            uiState.userAddedApps.isEmpty() &&
                            uiState.blockedApps.isEmpty() &&
                            uiState.detectedApps.isEmpty() &&
                            uiState.neverTrackedApps.isEmpty() &&
                            uiState.searchResults.isEmpty()
                        ) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (uiState.isScanningInstalledApps) {
                                                R.string.ui_loading
                                            } else {
                                                R.string.supported_apps_no_apps
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        item(key = "help_text") {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.tracking_rules_help),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddAppDialog) {
        val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
        AddAppDialog(
            installedApps = installedApps,
            onDismiss = { showAddAppDialog = false },
            onAddApp = { packageName, displayName ->
                viewModel.addCustomApp(packageName, displayName)
                showAddAppDialog = false
            }
        )
    }

    if (showMinPlayDialog) {
        MinimumPlayDurationDialog(
            initialMs = trackingRules.minimumPlayDurationMs,
            onDismiss = { showMinPlayDialog = false },
            onSave = { value ->
                trackingRules.minimumPlayDurationMs = value
                rulesRevision++
                showMinPlayDialog = false
            }
        )
    }

    if (showDefaultMaxDialog) {
        DefaultMaxDurationDialog(
            initialMs = trackingRules.defaultMaxMusicDurationMs,
            onDismiss = { showDefaultMaxDialog = false },
            onSave = { value ->
                trackingRules.defaultMaxMusicDurationMs = value
                rulesRevision++
                showDefaultMaxDialog = false
            }
        )
    }

    val durationApp = durationPackage?.let { packageName ->
        uiState.preinstalledApps.firstOrNull { it.packageName == packageName }
            ?: uiState.userAddedApps.firstOrNull { it.packageName == packageName }
    }
    durationApp?.let { app ->
        AppDurationDialog(
            app = app,
            trackingRules = trackingRules,
            onDismiss = { durationPackage = null },
            onSaved = {
                rulesRevision++
                durationPackage = null
            }
        )
    }

    if (showContentOverridesDialog) {
        ContentOverridesDialog(
            rules = uiState.contentOverrides,
            onAdd = viewModel::addContentOverride,
            onDelete = viewModel::removeContentOverride,
            onDismiss = { showContentOverridesDialog = false }
        )
    }
}

@Composable
private fun AppsHeading(title: String) {
    TempoSettingsSectionHeader(title, tempoTileSwatch(SettingsSection.TRACKING.tone).iconContainer)
}
