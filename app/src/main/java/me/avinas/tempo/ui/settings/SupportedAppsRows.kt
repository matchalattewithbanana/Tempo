package me.avinas.tempo.ui.settings

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.avinas.tempo.R
import me.avinas.tempo.data.InstalledApp
import me.avinas.tempo.data.local.entities.AppPreference
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.designsystem.TempoSettingsTokens
import me.avinas.tempo.designsystem.TempoSwitch
import me.avinas.tempo.ui.theme.GlassFrostSoft
import me.avinas.tempo.ui.util.displayDurationUnits

/**
 * Semaphore that limits the number of concurrent PackageManager icon loads.
 * PackageManager.getApplicationIcon() internally acquires locks on AssetManager/ResourcesImpl.
 * Without this limit, loading many icons in parallel causes severe lock contention which
 * can starve the main thread and trigger an ANR (Input dispatching timed out).
 */
private val iconLoadingSemaphore = Semaphore(permits = 4)

@Composable
internal fun TrackingRulesCard(
    minimumPlayDurationMs: Long,
    defaultMaxMusicDurationMs: Long?,
    overrideCount: Int,
    trackUnrecognizedApps: Boolean,
    onMinimumPlayClick: () -> Unit,
    onDefaultMaxClick: () -> Unit,
    onOverridesClick: () -> Unit,
    onTrackUnrecognizedChange: (Boolean) -> Unit
) {
    TempoSettingsGroup {
        TempoSettingsOption(
            title = stringResource(R.string.tracking_count_listen_after),
            subtitle = displayDurationUnits(minimumPlayDurationMs),
            onClick = onMinimumPlayClick
        )
        TempoSettingsOption(
            title = stringResource(R.string.tracking_default_max_duration),
            subtitle = defaultMaxMusicDurationMs?.let { displayDurationUnits(it) }
                ?: stringResource(R.string.tracking_no_limit),
            onClick = onDefaultMaxClick
        )
        TempoSettingsOption(
            title = stringResource(R.string.tracking_content_exceptions),
            subtitle = if (overrideCount == 0) {
                stringResource(R.string.tracking_content_exception_types)
            } else {
                pluralStringResource(
                    R.plurals.tracking_saved_rules,
                    overrideCount,
                    overrideCount
                )
            },
            onClick = onOverridesClick
        )
        TempoSettingsToggle(
            title = stringResource(R.string.supported_apps_track_unrecognized),
            subtitle = stringResource(R.string.supported_apps_track_unrecognized_desc),
            checked = trackUnrecognizedApps,
            onCheckedChange = onTrackUnrecognizedChange
        )
    }
}

@Composable
internal fun AppPreferenceItem(
    app: AppPreference,
    onToggle: (Boolean) -> Unit,
    onDurationClick: () -> Unit,
    durationSummary: String,
    onBlock: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    isUserAdded: Boolean = false,
    isInstalled: Boolean = false
) {
    val installed = if (isInstalled && app.isEnabled) {
        stringResource(R.string.supported_apps_installed)
    } else {
        null
    }
    TempoSettingsRow(
        title = app.displayName,
        subtitle = listOfNotNull(app.packageName, durationSummary, installed).joinToString("\n"),
        leading = { AppIcon(app.packageName, Modifier.size(TempoSettingsTokens.rowCookie)) },
        trailing = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TempoSwitch(checked = app.isEnabled, onCheckedChange = onToggle)
                Row {
                    IconButton(onClick = onDurationClick) {
                        Icon(
                            Icons.Default.Timer,
                            contentDescription = stringResource(R.string.tracking_duration_limit),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                        )
                    }

                    if (isUserAdded && onRemove != null) {
                        IconButton(onClick = onRemove) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(
                                    R.string.supported_apps_remove_action,
                                    app.displayName
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = 0.55f
                                )
                            )
                        }
                    }

                    if (!isUserAdded && onBlock != null) {
                        IconButton(onClick = onBlock) {
                            Icon(
                                Icons.Default.Block,
                                contentDescription = stringResource(
                                    R.string.supported_apps_block_action,
                                    app.displayName
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = 0.55f
                                )
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
internal fun BlockedAppItem(app: AppPreference, onUnblock: () -> Unit) {
    TempoSettingsRow(
        title = app.displayName,
        subtitle = app.packageName,
        leading = { AppIcon(app.packageName, Modifier.size(TempoSettingsTokens.rowCookie)) },
        trailing = {
            TextButton(onClick = onUnblock) {
                Text(stringResource(R.string.supported_apps_unblock))
            }
        }
    )
}

@Composable
internal fun DetectedAppItem(app: DetectedAppUi, onAllow: () -> Unit, onBlock: () -> Unit) {
    val heard = if (app.lastTitle.isNullOrBlank()) {
        null
    } else {
        stringResource(R.string.supported_apps_heard, app.lastTitle)
    }
    val detections = if (app.detectionCount > 1) {
        stringResource(
            R.string.supported_apps_detection_count,
            java.text.NumberFormat.getIntegerInstance(
                androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            ).format(app.detectionCount)
        )
    } else {
        null
    }

    AppDecisionRow(
        app.displayName,
        app.packageName,
        listOfNotNull(app.packageName, heard, detections).joinToString("\n"),
        onAllow,
        onBlock
    )
}

@Composable
internal fun AllowableAppItem(app: InstalledApp, onAllow: () -> Unit, onBlock: () -> Unit) {
    AppDecisionRow(app.displayName, app.packageName, app.packageName, onAllow, onBlock)
}

@Composable
private fun AppDecisionRow(
    name: String,
    packageName: String,
    details: String,
    onAllow: () -> Unit,
    onBlock: () -> Unit
) {
    TempoSettingsRow(
        title = name,
        subtitle = details,
        leading = { AppIcon(packageName, Modifier.size(TempoSettingsTokens.rowCookie)) },
        trailing = {
            Column {
                TextButton(onClick = onAllow) {
                    Text(stringResource(R.string.supported_apps_allow))
                }
                TextButton(onClick = onBlock) {
                    Text(stringResource(R.string.supported_apps_block))
                }
            }
        }
    )
}

@Composable
internal fun NeverTrackedAppItem(app: InstalledApp) {
    TempoSettingsRow(
        title = app.displayName,
        subtitle = app.packageName + "\n" + stringResource(R.string.supported_apps_never_tracked),
        leading = { AppIcon(app.packageName, Modifier.size(TempoSettingsTokens.rowCookie)) }
    )
}

@Composable
fun AppIcon(packageName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var icon by remember(packageName) { mutableStateOf<Drawable?>(null) }

    LaunchedEffect(packageName) {
        withContext(Dispatchers.IO) {
            try {
                iconLoadingSemaphore.withPermit {
                    icon = context.packageManager.getApplicationIcon(packageName)
                }
            } catch (_: Exception) {
                // Keep null on error (e.g. package not found)
            }
        }
    }

    if (icon != null) {
        Image(
            painter = coil3.compose.rememberAsyncImagePainter(icon),
            contentDescription = null,
            modifier = modifier,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit
        )
    } else {
        Box(
            modifier = modifier.background(GlassFrostSoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}
