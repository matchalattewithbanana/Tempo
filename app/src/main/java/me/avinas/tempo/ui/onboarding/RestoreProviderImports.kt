@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration.Companion.Underline
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.data.spotify.SpotifyJsonImportService
import me.avinas.tempo.data.youtube.YouTubeMusicImportService
import me.avinas.tempo.designsystem.BrandColors
import me.avinas.tempo.designsystem.StatusColors
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.spotify.SpotifyJsonImportUiState
import me.avinas.tempo.ui.utils.adaptiveSizeByCategory
import me.avinas.tempo.ui.youtube.TakeoutGuideDialog
import me.avinas.tempo.ui.youtube.YouTubeMusicImportUiState

@Composable
fun SpotifyJsonImportCard(
    uiState: SpotifyJsonImportUiState,
    importState: SpotifyJsonImportService.ImportState,
    onImport: (List<Uri>) -> Unit,
    onReset: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    // ponytail: hoisted accordion state; null = self-managed (legacy callers)
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null
) {
    val spotifyGreen = BrandColors.SpotifyGreen
    var internalExpanded by remember { mutableStateOf(false) }
    val isExpanded = expanded ?: internalExpanded

    fun setExpanded(value: Boolean) {
        if (expanded == null) {
            internalExpanded = value
        } else {
            onExpandedChange?.invoke(value)
        }
    }
    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            selectedUris = uris
            if (uris.isNotEmpty()) {
                setExpanded(true)
            }
        }

    LaunchedEffect(uiState) {
        if (uiState is SpotifyJsonImportUiState.Importing ||
            uiState is SpotifyJsonImportUiState.Completed
        ) {
            setExpanded(true)
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        variant = GlassCardVariant.LowProminence,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (uiState !is SpotifyJsonImportUiState.Importing) {
                            setExpanded(!isExpanded)
                        }
                    }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier =
                    Modifier
                        .size(adaptiveSizeByCategory(48.dp, 44.dp, 40.dp))
                        .background(spotifyGreen.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.spotify),
                        contentDescription = null,
                        modifier = Modifier.size(adaptiveSizeByCategory(28.dp, 26.dp, 24.dp))
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.onboarding_spotify_data_export),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.onboarding_import_from_json_files),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (uiState !is SpotifyJsonImportUiState.Importing) {
                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter =
                expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
                ) +
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>()),
                exit =
                shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
                ) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    when (uiState) {
                        is SpotifyJsonImportUiState.Idle -> {
                            Text(
                                text =
                                buildAnnotatedString {
                                    append("Get your data from ")
                                    withLink(
                                        LinkAnnotation.Url(
                                            url = "https://spotify.com/account/privacy",
                                            styles =
                                            TextLinkStyles(
                                                style =
                                                SpanStyle(
                                                    color = BrandColors.SpotifyGreen,
                                                    textDecoration = Underline
                                                )
                                            )
                                        )
                                    ) {
                                        append("spotify.com/account/privacy")
                                    }
                                    append(
                                        ", then select the JSON files. " +
                                            "You can also do this later from Settings."
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = {
                                    filePickerLauncher.launch(
                                        arrayOf("application/json", "text/plain", "*/*")
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = spotifyGreen),
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.onboarding_select_json_files))
                            }

                            if (selectedUris.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.apple_music_import_files_selected,
                                        selectedUris.size
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = spotifyGreen
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { onImport(selectedUris) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = spotifyGreen
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Text(
                                        stringResource(R.string.deezer_import_start),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        is SpotifyJsonImportUiState.Importing -> {
                            val (message, progress) =
                                when (importState) {
                                    is SpotifyJsonImportService.ImportState.Parsing -> {
                                        "Parsing ${importState.fileName}..." to
                                            (
                                                importState.filesProcessed.toFloat() /
                                                    importState.totalFiles.coerceAtLeast(1)
                                                )
                                    }

                                    is SpotifyJsonImportService.ImportState.Importing -> {
                                        "Importing ${importState.current}/${importState.total}" to
                                            (
                                                importState.current.toFloat() /
                                                    importState.total.coerceAtLeast(1)
                                                )
                                    }

                                    else -> {
                                        "Preparing..." to 0f
                                    }
                                }

                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = spotifyGreen,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }

                        is SpotifyJsonImportUiState.Completed -> {
                            val result = uiState.result
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = StatusColors.Success,
                                modifier = Modifier.size(40.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = stringResource(R.string.restore_import_complete),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                text = stringResource(
                                    R.string.import_track_event_summary,
                                    result.tracksImported,
                                    result.eventsCreated
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = onFinish,
                                colors = ButtonDefaults.buttonColors(containerColor = spotifyGreen),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Text(
                                    stringResource(R.string.common_continue),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        is SpotifyJsonImportUiState.Error -> {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = StatusColors.Failure,
                                modifier = Modifier.size(40.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onReset,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_retry))
                                }
                                Button(
                                    onClick = {
                                        selectedUris = emptyList()
                                        onReset()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = spotifyGreen
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.onboarding_select_files))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun YouTubeMusicImportCard(
    uiState: YouTubeMusicImportUiState,
    importState: YouTubeMusicImportService.ImportState,
    onImport: (List<Uri>) -> Unit,
    onReset: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    // ponytail: hoisted accordion state; null = self-managed (legacy callers)
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null
) {
    val youTubeRed = BrandColors.YouTube
    var internalExpanded by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    val isExpanded = expanded ?: internalExpanded

    fun setExpanded(value: Boolean) {
        if (expanded == null) {
            internalExpanded = value
        } else {
            onExpandedChange?.invoke(value)
        }
    }
    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            selectedUris = uris
            if (uris.isNotEmpty()) {
                setExpanded(true)
                onImport(uris)
            }
        }

    LaunchedEffect(uiState) {
        if (uiState is YouTubeMusicImportUiState.Importing ||
            uiState is YouTubeMusicImportUiState.Completed
        ) {
            setExpanded(true)
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is YouTubeMusicImportUiState.Completed) {
            kotlinx.coroutines.delay(2000)
            onFinish()
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        variant = GlassCardVariant.LowProminence,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (uiState !is YouTubeMusicImportUiState.Importing) {
                            setExpanded(!isExpanded)
                        }
                    }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier =
                    Modifier
                        .size(adaptiveSizeByCategory(48.dp, 44.dp, 40.dp))
                        .background(youTubeRed.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = youTubeRed,
                        modifier = Modifier.size(adaptiveSizeByCategory(28.dp, 26.dp, 24.dp))
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.onboarding_youtube_music_takeout),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.onboarding_import_from_youtube_takeout_zip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (uiState !is YouTubeMusicImportUiState.Importing) {
                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter =
                expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
                ) +
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>()),
                exit =
                shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
                ) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    when (uiState) {
                        is YouTubeMusicImportUiState.Idle -> {
                            Text(
                                text =
                                buildAnnotatedString {
                                    append("Get your data from ")
                                    withLink(
                                        LinkAnnotation.Url(
                                            url = "https://takeout.google.com",
                                            styles =
                                            TextLinkStyles(
                                                style = SpanStyle(
                                                    color = youTubeRed,
                                                    textDecoration = Underline
                                                )
                                            )
                                        )
                                    ) {
                                        append("takeout.google.com")
                                    }
                                    append(
                                        ", deselect all → select only " +
                                            "\"YouTube and YouTube Music\" → only " +
                                            "\"history\" → JSON format. Download the ZIP " +
                                            "and select it here directly (if Takeout split " +
                                            "the export into several ZIPs, " +
                                            "select all of them). You can also do this " +
                                            "later from Settings."
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            TextButton(
                                onClick = { showGuide = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayCircle,
                                    contentDescription = null,
                                    tint = youTubeRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.onboarding_see_how_to_do_it),
                                    color = youTubeRed,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Button(
                                onClick = {
                                    filePickerLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip",
                                            "application/json",
                                            "text/plain",
                                            "*/*"
                                        )
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = youTubeRed),
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_restore_import_button))
                            }
                        }

                        is YouTubeMusicImportUiState.Importing -> {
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
                                        "Importing ${importState.current}/${importState.total}" to
                                            (
                                                importState.current.toFloat() /
                                                    importState.total.coerceAtLeast(1)
                                                )
                                    }

                                    else -> {
                                        "Preparing..." to 0f
                                    }
                                }

                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = youTubeRed,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }

                        is YouTubeMusicImportUiState.Completed -> {
                            val result = uiState.result
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = StatusColors.Success,
                                modifier = Modifier.size(40.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = stringResource(R.string.restore_import_complete),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                text = stringResource(
                                    R.string.import_track_event_summary,
                                    result.tracksImported,
                                    result.eventsCreated
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = stringResource(R.string.onboarding_continuing_automatically),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        is YouTubeMusicImportUiState.Error -> {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = StatusColors.Failure,
                                modifier = Modifier.size(40.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onReset,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_retry))
                                }
                                Button(
                                    onClick = {
                                        selectedUris = emptyList()
                                        onReset()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = youTubeRed
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.onboarding_select_files))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            if (showGuide) {
                TakeoutGuideDialog(onDismiss = { showGuide = false })
            }
        }
    }
}
