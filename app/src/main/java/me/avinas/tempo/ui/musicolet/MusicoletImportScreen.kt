package me.avinas.tempo.ui.musicolet

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.avinas.tempo.R
import me.avinas.tempo.data.musicolet.MusicoletImportService
import me.avinas.tempo.designsystem.BrandColors
import me.avinas.tempo.designsystem.TempoSwitch
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.imports.ImportSelectionPreview
import me.avinas.tempo.ui.imports.ImportStep
import me.avinas.tempo.ui.imports.ImportStepHeading
import me.avinas.tempo.ui.imports.rememberImportReview
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoWarningBright

/** Musicolet's own accent, so the screen reads as its importer rather than a generic one. */
private val MusicoletAccent = BrandColors.Musicolet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicoletImportScreen(
    onNavigateBack: () -> Unit,
    viewModel: MusicoletImportViewModel = hiltViewModel()
) {
    val reviewImport = rememberImportReview()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val includeUndated by viewModel.includeUndatedPlays.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val pendingReport = (importState as? MusicoletImportService.ImportState.Completed)?.result
    val screenState = if (uiState is MusicoletImportUiState.Idle &&
        pendingReport?.isSuccess == true
    ) {
        MusicoletImportUiState.Completed(pendingReport)
    } else {
        uiState
    }
    val acknowledgeReport = {
        viewModel.resetState()
        onNavigateBack()
    }

    var selectedUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) selectedUri = uri
        }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.LibraryMusic,
                                contentDescription = null,
                                tint = MusicoletAccent,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_import_musicolet),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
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
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            },
            containerColor = Color.Transparent
        ) { padding ->
            Column(
                modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                ImportStepHeading(
                    when {
                        screenState is MusicoletImportUiState.Importing -> ImportStep.PROGRESS
                        screenState is MusicoletImportUiState.Idle -> {
                            if (selectedUri != null) ImportStep.PREVIEW else ImportStep.SOURCE
                        }
                        else -> ImportStep.RESULT
                    }
                )

                when (val state = screenState) {
                    is MusicoletImportUiState.Idle -> {
                        selectedUri?.let { uri ->
                            ImportSelectionPreview(
                                fileCount = 1,
                                onReview = {
                                    reviewImport(1) {
                                        selectedUri = null
                                        viewModel.importFile(context, uri)
                                    }
                                },
                                onClear = { selectedUri = null }
                            )
                        }
                        IdleContent(
                            includeUndated = includeUndated,
                            onIncludeUndatedChange = viewModel::setIncludeUndatedPlays,
                            onSelectFile = {
                                filePickerLauncher.launch(
                                    arrayOf("application/zip", "application/x-zip", "*/*")
                                )
                            }
                        )
                    }

                    is MusicoletImportUiState.Importing -> {
                        ImportingContent(importState = importState)
                    }

                    is MusicoletImportUiState.Completed -> {
                        CompletedContent(result = state.result, onDone = acknowledgeReport)
                    }

                    is MusicoletImportUiState.Error -> {
                        ErrorContent(
                            message = state.message,
                            onRetry = { viewModel.resetState() },
                            onNavigateBack = onNavigateBack
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun IdleContent(
    includeUndated: Boolean,
    onIncludeUndatedChange: (Boolean) -> Unit,
    onSelectFile: () -> Unit
) {
    GlassCard(contentPadding = PaddingValues(20.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.FileOpen,
                contentDescription = null,
                tint = MusicoletAccent,
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.musicolet_import_from_a_musicolet_backup),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text =
                stringResource(R.string.musicolet_in_musicolet_open_settings_backup),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onSelectFile,
                colors = ButtonDefaults.buttonColors(containerColor = MusicoletAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Default.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.onboarding_select_backup_file))
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    GlassCard(contentPadding = PaddingValues(16.dp)) {
        Column {
            Text(
                text = stringResource(R.string.musicolet_what_musicolet_actually_stores),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text =
                stringResource(R.string.musicolet_musicolet_keeps_a_play_count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text =
                stringResource(R.string.musicolet_these_plays_are_recorded_as),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    GlassCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.musicolet_include_undated_plays),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text =
                    stringResource(R.string.musicolet_musicolet_counts_plays_from_before),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            TempoSwitch(checked = includeUndated, onCheckedChange = onIncludeUndatedChange)
        }
    }
}

@Composable
private fun ImportingContent(importState: MusicoletImportService.ImportState) {
    GlassCard(contentPadding = PaddingValues(24.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            CircularProgressIndicator(color = MusicoletAccent, modifier = Modifier.size(48.dp))

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.youtube_importing),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            val (message, progress) =
                when (importState) {
                    is MusicoletImportService.ImportState.Parsing -> {
                        val label = if (importState.fileName.isBlank()) {
                            stringResource(R.string.musicolet_read_backup)
                        } else {
                            stringResource(R.string.musicolet_read_file, importState.fileName)
                        }
                        val fraction = importState.filesProcessed.toFloat() /
                            importState.totalFiles.coerceAtLeast(1)
                        label to fraction
                    }

                    is MusicoletImportService.ImportState.Importing -> {
                        val label = stringResource(
                            R.string.musicolet_progress,
                            importState.current,
                            importState.total,
                            importState.tracksImported,
                            importState.eventsCreated
                        )
                        val fraction = importState.current.toFloat() /
                            importState.total.coerceAtLeast(1)
                        label to fraction
                    }

                    else -> stringResource(R.string.deezer_import_preparing) to 0f
                }

            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = MusicoletAccent,
                trackColor = GlassFrostSoft
            )
        }
    }
}

@Composable
private fun CompletedContent(result: MusicoletImportService.ImportResult, onDone: () -> Unit) {
    val hasWarnings =
        result.errors.isNotEmpty() || result.warnings.isNotEmpty() || result.droppedPlays > 0 ||
            result.truncated ||
            result.undatedPlays > result.anchoredUndatedPlays ||
            result.unmatchedPeriodPlays > 0
    GlassCard(contentPadding = PaddingValues(24.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (hasWarnings) Icons.Default.Warning else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MusicoletAccent,
                modifier = Modifier.size(56.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(
                    if (hasWarnings) {
                        R.string.import_report_with_warnings
                    } else {
                        R.string.restore_import_complete
                    }
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(16.dp))

            StatRow(stringResource(R.string.musicolet_songs), result.songsImported)
            StatRow(stringResource(R.string.musicolet_events), result.eventsCreated)
            StatRow(stringResource(R.string.musicolet_tracks), result.tracksImported)
            StatRow(stringResource(R.string.musicolet_duplicates), result.duplicatesSkipped)
            if (result.periodFilesRead > 0) {
                StatRow(stringResource(R.string.musicolet_months), result.periodFilesRead)
            }
            if (result.lastPlayedAnchors > 0) {
                StatRow(
                    stringResource(R.string.musicolet_anchors),
                    result.lastPlayedAnchors
                )
            }

            val period = formatPeriod(result.earliestPlayMs, result.latestPlayMs)
            if (period != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.musicolet_period, period),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (result.undatedPlays > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (result.anchoredUndatedPlays > 0) {
                        stringResource(
                            R.string.musicolet_anchored,
                            result.anchoredUndatedPlays
                        )
                    } else {
                        stringResource(R.string.musicolet_undated, result.undatedPlays)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            if (result.unmatchedPeriodPlays > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.musicolet_unmatched,
                        result.unmatchedPeriodPlays
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            if (result.droppedPlays > 0 || result.truncated) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.musicolet_skipped_plays, result.droppedPlays),
                    style = MaterialTheme.typography.bodySmall,
                    color = TempoWarningBright,
                    textAlign = TextAlign.Center
                )
            }

            if (result.warnings.isNotEmpty() || result.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = (result.warnings + result.errors).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_done))
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: Number) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.musicolet_count, value.toLong()),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit, onNavigateBack: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(24.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = null,
                tint = TempoError,
                modifier = Modifier.size(56.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.extension_import_failed_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = message,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onNavigateBack, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.restore_cancel))
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = MusicoletAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.deezer_import_try_again))
                }
            }
        }
    }
}

/** `Mar 2019 – Oct 2026`, or null when the import placed no dated plays. */
private fun formatPeriod(earliestMs: Long?, latestMs: Long?): String? {
    if (earliestMs == null || latestMs == null) return null
    val format = java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.getDefault())
    val start = format.format(java.util.Date(earliestMs))
    val end = format.format(java.util.Date(latestMs))
    return if (start == end) start else "$start – $end"
}
