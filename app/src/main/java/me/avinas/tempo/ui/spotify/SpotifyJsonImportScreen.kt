package me.avinas.tempo.ui.spotify

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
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
import androidx.compose.ui.text.AnnotatedString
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
import me.avinas.tempo.data.spotify.SpotifyJsonImportService
import me.avinas.tempo.designsystem.BrandColors
import me.avinas.tempo.designsystem.TempoSwitchRow
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.imports.ImportStep
import me.avinas.tempo.ui.imports.ImportStepHeading
import me.avinas.tempo.ui.imports.rememberImportReview
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.theme.TempoError
import me.avinas.tempo.ui.theme.TempoWarningBright

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyJsonImportScreen(
    onNavigateBack: () -> Unit,
    viewModel: SpotifyJsonImportViewModel = hiltViewModel()
) {
    val reviewImport = rememberImportReview()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var includePrivateSessions by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        selectedUris = uris
        includePrivateSessions = false
    }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_import_spotify_json),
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
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            },
            containerColor = Color.Transparent
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                ImportStepHeading(
                    when {
                        uiState is SpotifyJsonImportUiState.Importing -> ImportStep.PROGRESS
                        uiState is SpotifyJsonImportUiState.Idle -> {
                            if (selectedUris.isNotEmpty()) ImportStep.PREVIEW else ImportStep.SOURCE
                        }
                        else -> ImportStep.RESULT
                    }
                )

                when (uiState) {
                    is SpotifyJsonImportUiState.Idle -> {
                        IdleContent(
                            selectedUris = selectedUris,
                            includePrivateSessions = includePrivateSessions,
                            onIncludePrivateSessionsChange = { includePrivateSessions = it },
                            onSelectFiles = {
                                filePickerLauncher.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/json",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            },
                            onImport = {
                                if (selectedUris.isNotEmpty()) {
                                    val selection = selectedUris.toList()
                                    val includePrivate = includePrivateSessions
                                    reviewImport(selection.size) {
                                        viewModel.importFiles(context, selection, includePrivate)
                                    }
                                }
                            },
                            onClearSelection = {
                                selectedUris = emptyList()
                                includePrivateSessions = false
                            }
                        )
                    }

                    is SpotifyJsonImportUiState.Importing -> {
                        ImportingContent(importState = importState)
                    }

                    is SpotifyJsonImportUiState.Completed -> {
                        CompletedContent(
                            result = (uiState as SpotifyJsonImportUiState.Completed).result,
                            onDone = {
                                viewModel.resetState()
                                selectedUris = emptyList()
                                includePrivateSessions = false
                            },
                            onNavigateBack = onNavigateBack
                        )
                    }

                    is SpotifyJsonImportUiState.Error -> {
                        ErrorContent(
                            message = (uiState as SpotifyJsonImportUiState.Error).message,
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
private fun IdleContent(
    selectedUris: List<Uri>,
    includePrivateSessions: Boolean,
    onIncludePrivateSessionsChange: (Boolean) -> Unit,
    onSelectFiles: () -> Unit,
    onImport: () -> Unit,
    onClearSelection: () -> Unit
) {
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
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.spotify_import_from_spotify_data_export),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = privacyLink(R.string.spotify_export_instructions),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onSelectFiles,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandColors.SpotifyGreen,
                    contentColor = BrandColors.SpotifyBlack
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Default.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.spotify_import_select_files))
            }

            if (selectedUris.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))

                GlassCard(
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(
                                R.string.apple_music_import_files_selected,
                                selectedUris.size
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(R.string.spotify_ready_to_import),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                TempoSwitchRow(
                    title = stringResource(R.string.spotify_import_include_private_sessions),
                    subtitle = stringResource(R.string.spotify_import_private_sessions_description),
                    checked = includePrivateSessions,
                    onCheckedChange = onIncludePrivateSessionsChange
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onClearSelection,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.deezer_import_clear))
                    }

                    Button(
                        onClick = onImport,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandColors.SpotifyGreen,
                            contentColor = BrandColors.SpotifyBlack
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.deezer_import_start))
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    GlassCard(
        contentPadding = PaddingValues(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.spotify_how_to_get_your_spotify),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            val steps = listOf(
                privacyLink(R.string.spotify_export_step_privacy),
                AnnotatedString(stringResource(R.string.spotify_export_step_request)),
                AnnotatedString(stringResource(R.string.spotify_export_step_wait)),
                AnnotatedString(stringResource(R.string.spotify_import_download_export)),
                AnnotatedString(stringResource(R.string.spotify_import_select_export))
            )

            steps.forEach { step ->
                Text(
                    text = step,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun ImportingContent(importState: SpotifyJsonImportService.ImportState) {
    GlassCard(
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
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

            val (message, progress) = when (importState) {
                is SpotifyJsonImportService.ImportState.Parsing -> {
                    val fraction = importState.filesProcessed.toFloat() /
                        importState.totalFiles.coerceAtLeast(1)
                    stringResource(R.string.spotify_parsing_file, importState.fileName) to fraction
                }
                is SpotifyJsonImportService.ImportState.Importing -> {
                    val label = stringResource(
                        R.string.spotify_entry_progress,
                        importState.current,
                        importState.total,
                        importState.tracksImported,
                        importState.eventsCreated
                    )
                    label to (importState.current.toFloat() / importState.total.coerceAtLeast(1))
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
                color = MaterialTheme.colorScheme.primary,
                trackColor = GlassFrostSoft
            )
        }
    }
}

@Composable
private fun CompletedContent(
    result: SpotifyJsonImportService.ImportResult,
    onDone: () -> Unit,
    onNavigateBack: () -> Unit
) {
    GlassCard(
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.restore_import_complete),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(16.dp))

            StatRow(stringResource(R.string.spotify_report_tracks), result.tracksImported)
            StatRow(stringResource(R.string.spotify_report_events), result.eventsCreated)
            StatRow(stringResource(R.string.spotify_report_duplicates), result.duplicatesSkipped)
            if (result.podcastsSkipped > 0) {
                StatRow(stringResource(R.string.spotify_report_podcasts), result.podcastsSkipped)
            }
            if (result.audiobooksSkipped > 0) {
                StatRow(
                    stringResource(R.string.spotify_report_audiobooks),
                    result.audiobooksSkipped
                )
            }
            if (result.privateSessionsSkipped > 0) {
                StatRow(
                    stringResource(R.string.spotify_report_private_sessions_skipped),
                    result.privateSessionsSkipped
                )
            }
            if (result.lowQualitySkipped > 0) {
                StatRow(
                    stringResource(R.string.spotify_report_low_quality),
                    result.lowQualitySkipped
                )
            }
            StatRow(stringResource(R.string.spotify_report_files), result.filesProcessed)

            if (result.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.spotify_import_warnings, result.errors.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = TempoWarningBright
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    onDone()
                    onNavigateBack()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandColors.SpotifyGreen,
                    contentColor = BrandColors.SpotifyBlack
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.lastfm_done))
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: Int) {
    Row(
        modifier = Modifier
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
                    Text(stringResource(R.string.restore_cancel))
                }

                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandColors.SpotifyGreen,
                        contentColor = BrandColors.SpotifyBlack
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.stats_error_retry))
                }
            }
        }
    }
}

@Composable
private fun privacyLink(@androidx.annotation.StringRes message: Int): AnnotatedString {
    val address = "spotify.com/account/privacy"
    val copy = stringResource(message, address)
    val color = MaterialTheme.colorScheme.primary
    if (address !in copy) return AnnotatedString(copy)
    return buildAnnotatedString {
        append(copy.substringBefore(address))
        withLink(
            LinkAnnotation.Url(
                url = "https://$address",
                styles = TextLinkStyles(
                    style = SpanStyle(color = color, textDecoration = TextDecoration.Underline)
                )
            )
        ) {
            append(address)
        }
        append(copy.substringAfter(address))
    }
}
