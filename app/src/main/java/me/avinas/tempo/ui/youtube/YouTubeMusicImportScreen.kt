package me.avinas.tempo.ui.youtube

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
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.avinas.tempo.R
import me.avinas.tempo.data.youtube.YouTubeMusicImportService
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.imports.ImportSelectionPreview
import me.avinas.tempo.ui.imports.ImportStep
import me.avinas.tempo.ui.imports.ImportStepHeading
import me.avinas.tempo.ui.imports.rememberImportReview
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoWarningBright
import me.avinas.tempo.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeMusicImportScreen(
    onNavigateBack: () -> Unit,
    viewModel: YouTubeMusicImportViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val reviewImport = rememberImportReview()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val pendingReport = (importState as? YouTubeMusicImportService.ImportState.Completed)?.result
    val screenState = if (uiState is YouTubeMusicImportUiState.Idle &&
        pendingReport?.isSuccess == true
    ) {
        YouTubeMusicImportUiState.Completed(pendingReport)
    } else {
        uiState
    }
    val acknowledgeReport = {
        viewModel.resetState()
        onNavigateBack()
    }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            selectedUris = uris
        }

    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = YouTubeRed,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_import_youtube_music),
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
                    colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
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
                        screenState is YouTubeMusicImportUiState.Importing -> ImportStep.PROGRESS
                        screenState is YouTubeMusicImportUiState.Idle -> {
                            if (selectedUris.isNotEmpty()) ImportStep.PREVIEW else ImportStep.SOURCE
                        }
                        else -> ImportStep.RESULT
                    }
                )

                when (screenState) {
                    is YouTubeMusicImportUiState.Idle -> {
                        if (selectedUris.isNotEmpty()) {
                            ImportSelectionPreview(
                                fileCount = selectedUris.size,
                                onReview = {
                                    val selection = selectedUris.toList()
                                    reviewImport(selection.size) {
                                        selectedUris = emptyList()
                                        viewModel.importFiles(context, selection)
                                    }
                                },
                                onClear = { selectedUris = emptyList() }
                            )
                        }
                        IdleContent(
                            onSelectFiles = {
                                filePickerLauncher.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip",
                                        "application/json",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            }
                        )
                    }

                    is YouTubeMusicImportUiState.Importing -> {
                        ImportingContent(importState = importState)
                    }

                    is YouTubeMusicImportUiState.Completed -> {
                        CompletedContent(
                            result = (screenState as YouTubeMusicImportUiState.Completed).result,
                            onDone = acknowledgeReport
                        )
                    }

                    is YouTubeMusicImportUiState.Error -> {
                        ErrorContent(
                            message = (screenState as YouTubeMusicImportUiState.Error).message,
                            onRetry = {
                                viewModel.resetState()
                            },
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
private fun IdleContent(onSelectFiles: () -> Unit) {
    GlassCard(
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.FileOpen,
                contentDescription = null,
                tint = YouTubeRed,
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.youtube_import_from_youtube_takeout),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text =
                buildAnnotatedString {
                    append("Export your data from ")
                    withLink(
                        LinkAnnotation.Url(
                            url = "https://takeout.google.com",
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = YouTubeRed,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) {
                        append("takeout.google.com")
                    }
                    append(
                        " — the animated walkthrough below shows exactly what to click. " +
                            "Both JSON and HTML formats work, and you don't need to extract the ZIP."
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onSelectFiles,
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = YouTubeRed
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Default.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.backup_restore_import_button))
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    GlassCard(
        contentPadding = PaddingValues(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.youtube_how_to_get_your_file),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            TakeoutTutorial()

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.youtube_large_exports_are_split_into),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            Text(
                text = stringResource(R.string.youtube_only_youtube_music_entries_are),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            Text(
                text = stringResource(R.string.youtube_takeout_only_includes_plays_recorded),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            Text(
                text = stringResource(R.string.youtube_albums_album_art_and_genres),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ImportingContent(importState: YouTubeMusicImportService.ImportState) {
    GlassCard(
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            CircularProgressIndicator(
                color = YouTubeRed,
                modifier = Modifier.size(48.dp)
            )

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
                    is YouTubeMusicImportService.ImportState.Parsing -> {
                        "Parsing ${importState.fileName}..." to
                            (
                                importState.filesProcessed.toFloat() /
                                    importState.totalFiles.coerceAtLeast(1)
                                )
                    }

                    is YouTubeMusicImportService.ImportState.Importing -> {
                        "Importing ${importState.current}/${importState.total} entries\n" +
                            (
                                "${importState.tracksImported} tracks, " +
                                    "${importState.eventsCreated} events"
                                ) to
                            (importState.current.toFloat() / importState.total.coerceAtLeast(1))
                    }

                    else -> {
                        "Preparing..." to 0f
                    }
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
                color = YouTubeRed,
                trackColor = GlassFrostSoft
            )
        }
    }
}

@Composable
private fun CompletedContent(result: YouTubeMusicImportService.ImportResult, onDone: () -> Unit) {
    val hasWarnings = result.errors.isNotEmpty()
    GlassCard(
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (hasWarnings) Icons.Default.Warning else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = YouTubeRed,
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

            StatRow("Tracks imported", result.tracksImported)
            StatRow("Listening events", result.eventsCreated)
            StatRow("Duplicates skipped", result.duplicatesSkipped)
            if (result.podcastsSkipped > 0) {
                StatRow("Podcasts skipped", result.podcastsSkipped)
            }
            StatRow("Files processed", result.filesProcessed)

            if (result.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = result.errors.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TempoWarningBright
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
private fun StatRow(label: String, value: Int) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit, onNavigateBack: () -> Unit) {
    GlassCard(
        contentPadding = PaddingValues(24.dp)
    ) {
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
                text = stringResource(R.string.restore_import_failed),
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
                OutlinedButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_cancel))
                }

                Button(
                    onClick = onRetry,
                    colors =
                    ButtonDefaults.buttonColors(
                        containerColor = YouTubeRed
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_retry))
                }
            }
        }
    }
}
