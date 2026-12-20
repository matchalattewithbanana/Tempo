package me.avinas.tempo.ui.settings

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.importexport.BackupAppearanceStatus
import me.avinas.tempo.data.importexport.BackupExportFormat
import me.avinas.tempo.data.importexport.ImportConflictStrategy
import me.avinas.tempo.data.importexport.ImportExportResult
import me.avinas.tempo.ui.components.CachedAsyncImage
import me.avinas.tempo.ui.components.DeepOceanBackground
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.components.SettingsSectionHeader
import me.avinas.tempo.ui.components.SettingsSwitch
import me.avinas.tempo.ui.components.TempoCircularLoadingIndicator
import me.avinas.tempo.ui.components.TempoDropdownMenu
import me.avinas.tempo.ui.components.TempoDropdownMenuItem
import me.avinas.tempo.ui.components.TempoEmblemStyle
import me.avinas.tempo.ui.components.TempoIcons
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator
import me.avinas.tempo.ui.components.TempoSettingsCategoryHero
import me.avinas.tempo.ui.components.TempoSnackbar
import me.avinas.tempo.ui.util.displayAbsoluteTimestamp
import me.avinas.tempo.utils.FormatUtils.formatBytes

/**
 * Dedicated Backup & Restore screen with Google Drive integration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
    onNavigateBack: () -> Unit,
    viewModel: BackupRestoreViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importExportProgress by viewModel.importExportProgress.collectAsStateWithLifecycle()
    val importExportResult by viewModel.importExportResult.collectAsStateWithLifecycle()
    val conflictDialogUri by viewModel.showConflictDialog.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()

    // Google Drive states
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val isSignedIn by viewModel.isSignedIn.collectAsStateWithLifecycle()
    val driveBackups by viewModel.driveBackups.collectAsStateWithLifecycle()
    val backupSettings by viewModel.backupSettings.collectAsStateWithLifecycle()
    val driveOperation by viewModel.driveOperation.collectAsStateWithLifecycle()
    val driveRestoreDialog by viewModel.showDriveRestoreDialog.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    // Get Activity context for Credential Manager
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = context as? Activity

    // Track if we've shown the activity error to avoid spamming
    var activityErrorShown by remember { mutableStateOf(false) }

    // A backup/restore runs on an application scope and survives this screen,
    // but blocking back while one is active prevents the user from accidentally
    // leaving in the middle of a long operation with no visible progress.
    val isOperationActive = driveOperation is DriveOperationState.Downloading ||
        driveOperation is DriveOperationState.Restoring ||
        driveOperation is DriveOperationState.Uploading ||
        importExportProgress != null
    BackHandler(enabled = isOperationActive) { }
    // Handle sign-in request from ViewModel
    val signInRequested by viewModel.signInRequested.collectAsStateWithLifecycle()
    val sessionRestoreRequested by viewModel.sessionRestoreRequested.collectAsStateWithLifecycle()
    val consentRequested by viewModel.consentRequested.collectAsStateWithLifecycle()

    // Consent Flow Launcher
    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onConsentComplete(result.resultCode == Activity.RESULT_OK)
    }

    // Bridge Activity context for sign-in
    LaunchedEffect(signInRequested) {
        if (signInRequested) {
            if (activity != null) {
                viewModel.onSignInReady(activity)
            } else {
                viewModel.cancelSignIn()
                if (!activityErrorShown) {
                    snackbarHostState.showSnackbar("Cannot sign in: Activity not available")
                    activityErrorShown = true
                }
            }
        }
    }

    // Bridge Activity context for session restore on screen launch
    LaunchedEffect(sessionRestoreRequested) {
        if (sessionRestoreRequested && activity != null) {
            viewModel.onSessionRestoreReady(activity)
        }
    }

    // Handle Drive Consent Flow
    LaunchedEffect(consentRequested) {
        if (consentRequested) {
            val pendingIntent = viewModel.getDriveConsentPendingIntent()
            if (pendingIntent != null) {
                try {
                    val intentSenderRequest = IntentSenderRequest.Builder(
                        pendingIntent.intentSender
                    ).build()
                    consentLauncher.launch(intentSenderRequest)
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("Failed to open consent screen: ${e.message}")
                    viewModel.onConsentComplete(false)
                }
            } else {
                // No pending intent means consent isn't actually needed
                viewModel.onConsentComplete(true)
            }
        }
    }

    // File picker for import (ZIP)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.startImport(it) }
    }

    // File creator for export (ZIP)
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportData(it) }
    }

    val upstreamExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportData(it, BackupExportFormat.UPSTREAM_V9) }
    }
    var showExportFormat by rememberSaveable { mutableStateOf(false) }
    if (showExportFormat) {
        AlertDialog(
            onDismissRequest = { showExportFormat = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.backup_export_format_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.backup_export_format_description))
                    TextButton(onClick = {
                        showExportFormat = false
                        upstreamExportLauncher.launch(
                            "tempo_backup_v9_${System.currentTimeMillis()}.tempo"
                        )
                    }) {
                        Text(stringResource(R.string.backup_export_format_v9))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showExportFormat = false
                    exportLauncher.launch("tempo_backup_${System.currentTimeMillis()}.zip")
                }) {
                    Text(stringResource(R.string.backup_export_format_full))
                }
            }
        )
    }

    // Show result snackbar after successful import/restore
    LaunchedEffect(importExportResult) {
        importExportResult?.let { result ->
            when (result) {
                is ImportExportResult.Success -> {
                    val summary = resources.getString(
                        R.string.settings_import_success,
                        result.totalRecords,
                        result.imagesCount
                    )
                    val appearance = when (result.appearanceStatus) {
                        BackupAppearanceStatus.INCLUDED -> R.string.backup_appearance_included
                        BackupAppearanceStatus.RESTORED -> R.string.backup_appearance_restored
                        BackupAppearanceStatus.UNCHANGED -> R.string.backup_appearance_unchanged
                        null -> null
                    }
                    val reconciliation = if (result.eventsSkipped > 0 ||
                        result.eventsReplaced > 0
                    ) {
                        resources.getString(
                            R.string.backup_restore_reconciliation_result,
                            result.eventsCount,
                            result.eventsReplaced,
                            result.eventsSkipped
                        )
                    } else {
                        null
                    }
                    snackbarHostState.showSnackbar(
                        listOfNotNull(
                            summary,
                            reconciliation,
                            appearance?.let { resources.getString(it) }
                        ).joinToString("\n")
                    )
                }
                is ImportExportResult.Error -> {
                    snackbarHostState.showSnackbar(result.message)
                }
            }
            viewModel.clearImportExportResult()
        }
    }

    // Show Drive operation results
    LaunchedEffect(driveOperation) {
        when (val op = driveOperation) {
            is DriveOperationState.Success -> {
                snackbarHostState.showSnackbar(op.message)
                viewModel.clearDriveOperation(op)
            }
            is DriveOperationState.Error -> {
                snackbarHostState.showSnackbar(op.message)
                viewModel.clearDriveOperation(op)
            }
            else -> {}
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_backup_restore),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        enabled = !isOperationActive
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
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
        },
        snackbarHost = { SnackbarHost(snackbarHostState) { TempoSnackbar(it) } }
    ) { padding ->
        // The root navigation already draws the selected Appearance backdrop.
        // Avoid a second full-screen gradient when displaying this page.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // Subpages use a readable centered pane at expanded widths.
            // Compose only the visible backup sections instead of the entire page.
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .widthIn(max = 960.dp)
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                item(key = "overview") {
                    TempoSettingsCategoryHero(
                        title = stringResource(R.string.settings_backup_restore),
                        subtitle = stringResource(R.string.backup_restore_appearance_scope),
                        icon = Icons.Default.CloudDownload,
                        style = TempoEmblemStyle.MEMORY
                    )
                    Spacer(Modifier.height(16.dp))
                    DataOverviewSection(uiState)
                    Spacer(Modifier.height(16.dp))
                }
                item(key = "drive") {
                    GoogleDriveSection(
                        isSignedIn = isSignedIn,
                        googleAccount = googleAccount,
                        driveBackups = driveBackups,
                        backupSettings = backupSettings,
                        driveOperation = driveOperation,
                        onSignIn = viewModel::requestSignIn,
                        onSignOut = viewModel::signOut,
                        onBackupNow = viewModel::backupToDrive,
                        onRestore = viewModel::startDriveRestore,
                        onDelete = viewModel::deleteDriveBackup,
                        onRefreshBackups = viewModel::loadDriveBackups
                    )
                    Spacer(Modifier.height(24.dp))
                }
                item(key = "automatic") {
                    AutomaticBackupSection(
                        backupSettings = backupSettings,
                        onSetInterval = viewModel::setBackupInterval,
                        onSetWifiOnly = viewModel::setWifiOnly
                    )
                    Spacer(Modifier.height(24.dp))
                }
                item(key = "local") {
                    LocalBackupSection(
                        uiState = uiState,
                        onToggleLocalImages = viewModel::toggleIncludeLocalImages,
                        onChooseAutoBackupFolder = viewModel::chooseLocalBackupFolder,
                        onExport = { showExportFormat = true },
                        onImport = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream"
                                )
                            )
                        }
                    )
                    Spacer(Modifier.height(24.dp))
                }
                item(key = "tips") {
                    BackupTipsCard()
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    // Progress Dialog
    importExportProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = { /* Cannot dismiss while in progress */ },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    if (driveOperation == DriveOperationState.Restoring) {
                        "Restoring..."
                    } else if (progress.phase.contains("Import", ignoreCase = true)) {
                        "Importing..."
                    } else {
                        "Exporting..."
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = progress.phase,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    if (progress.isIndeterminate || progress.total <= 0) {
                        TempoCircularLoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        TempoLinearLoadingIndicator(
                            progress = {
                                (progress.current.toFloat() / progress.total.toFloat()).coerceIn(
                                    0f,
                                    1f
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${progress.current}/${progress.total}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = { }
        )
    }

    // Local Conflict Resolution Dialog
    conflictDialogUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelImport() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    stringResource(R.string.settings_import_options),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.settings_import_conflict_msg),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.backup_restore_duplicate_explanation),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.importData(uri, ImportConflictStrategy.REPLACE) }
                ) {
                    Text(
                        stringResource(R.string.settings_replace_existing),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    TextButton(onClick = { viewModel.cancelImport() }) {
                        Text(
                            stringResource(R.string.appearance_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { viewModel.importData(uri, ImportConflictStrategy.SKIP) }
                    ) {
                        Text(
                            stringResource(R.string.settings_skip_duplicates),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }

    // Drive Restore Confirmation Dialog
    driveRestoreDialog?.let { backup ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelDriveRestore() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            icon = {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    stringResource(R.string.tempo_restore_from_cloud),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(
                            R.string.backup_restore_confirm_date,
                            displayAbsoluteTimestamp(backup.createdAt)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.restore_backup_size,
                            formatBytes(backup.sizeBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (backup.appVersion != null) {
                        Text(
                            text = stringResource(
                                R.string.settings_backup_app_version,
                                backup.appVersion
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.backup_restore_duplicate_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.restoreFromDrive(backup, ImportConflictStrategy.REPLACE) }
                ) {
                    Text(
                        stringResource(R.string.settings_replace_existing),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    TextButton(onClick = { viewModel.cancelDriveRestore() }) {
                        Text(
                            stringResource(R.string.appearance_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.restoreFromDrive(backup, ImportConflictStrategy.SKIP)
                        }
                    ) {
                        Text(
                            stringResource(R.string.settings_skip_duplicates),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }

    // Drive Operation Progress Dialog
    when (val op = driveOperation) {
        is DriveOperationState.SigningIn,
        is DriveOperationState.Loading,
        is DriveOperationState.Restoring -> if (importExportProgress == null) {
            AlertDialog(
                onDismissRequest = { },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                title = {
                    Text(
                        when (op) {
                            DriveOperationState.SigningIn -> "Signing in..."
                            DriveOperationState.Loading -> "Loading..."
                            DriveOperationState.Restoring -> "Restoring..."
                            else -> ""
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TempoCircularLoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp
                        )
                    }
                },
                confirmButton = { }
            )
        }
        is DriveOperationState.Uploading -> {
            AlertDialog(
                onDismissRequest = { },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                title = {
                    Text(
                        stringResource(R.string.tempo_uploading_to_google_drive),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TempoLinearLoadingIndicator(
                            progress = { op.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "${(op.progress * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = { }
            )
        }
        is DriveOperationState.Downloading -> {
            AlertDialog(
                onDismissRequest = { },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                title = {
                    Text(
                        stringResource(R.string.tempo_downloading_from_google_drive),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TempoLinearLoadingIndicator(
                            progress = { op.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "${(op.progress * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = { }
            )
        }
        else -> { }
    }
}

@Composable
private fun DataOverviewSection(uiState: BackupRestoreUiState) {
    SettingsSectionHeader(stringResource(R.string.backup_restore_data_header))

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        variant = GlassCardVariant.LowProminence
    ) {
        AnimatedVisibility(
            visible = !uiState.isLoading,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                DataStatItem(
                    Icons.Default.MusicNote,
                    uiState.trackCount,
                    stringResource(R.string.backup_restore_tracks_label)
                )
                DataStatItem(
                    Icons.Default.Person,
                    uiState.artistCount,
                    stringResource(R.string.backup_restore_artists_label)
                )
                DataStatItem(
                    Icons.Default.History,
                    uiState.eventCount,
                    stringResource(R.string.backup_restore_plays_label)
                )
                DataStatItem(
                    Icons.Default.Image,
                    uiState.localImageCount,
                    stringResource(R.string.backup_restore_images_label)
                )
            }
        }

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp),
                contentAlignment = Alignment.Center
            ) {
                TempoCircularLoadingIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}
