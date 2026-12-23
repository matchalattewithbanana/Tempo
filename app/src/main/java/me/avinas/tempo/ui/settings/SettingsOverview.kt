package me.avinas.tempo.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.data.drive.BackupSettings
import me.avinas.tempo.data.drive.BackupStatus
import me.avinas.tempo.designsystem.TempoSearchField
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsTokens
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.appearance.presetLabel
import me.avinas.tempo.ui.components.TempoSettingsBento
import me.avinas.tempo.ui.components.TempoSettingsDestination
import me.avinas.tempo.ui.components.TempoTileTone
import me.avinas.tempo.ui.theme.LocalTempoAppearance

/**
 * Settings overview is a navigation/search surface only.
 * It owns no preference state and does not duplicate settings implementations.
 */
@Composable
internal fun SettingsOverview(
    query: String,
    onQueryChange: (String) -> Unit,
    listState: LazyListState,
    onSectionSelected: (SettingsSection) -> Unit,
    onSettingSelected: (SettingsGroup) -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    gamificationEnabled: Boolean,
    analyticsConfigured: Boolean,
    spotifyConnected: Boolean,
    spotifyAccountLoaded: Boolean,
    isXiaomiDevice: Boolean,
    onSpotify: () -> Unit = { onSectionSelected(SettingsSection.CONNECTIONS) },
    runtime: SettingsRuntimeStatus = SettingsRuntimeStatus(),
    language: String = "",
    version: String = "",
    backup: BackupSettings = BackupSettings(),
    lastFmConnected: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val focusManager = LocalFocusManager.current
            TempoSearchField(
                query = query,
                onQueryChange = onQueryChange,
                label = stringResource(R.string.settings_search_label),
                clearLabel = stringResource(R.string.stats_search_clear),
                onSearch = { focusManager.clearFocus() },
                modifier = Modifier
                    .widthIn(max = TempoSettingsTokens.maxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = TempoSpacing.large, vertical = TempoSpacing.tiny)
            )
        }

        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val directMatches = if (tokens.isEmpty()) {
            emptyList()
        } else {
            SettingsDestination.entries.filter {
                it.isAvailableOnDevice(isXiaomiDevice)
            }.map { destination ->
                Triple(
                    destination,
                    stringResource(destination.titleRes),
                    stringResource(destination.subtitleRes)
                )
            }.filter { (_, title, subtitle) ->
                tokens.all { token ->
                    title.contains(token, ignoreCase = true) ||
                        subtitle.contains(token, ignoreCase = true)
                }
            }
        }
        val sectionMatches = if (tokens.isEmpty()) {
            emptyList()
        } else {
            SettingsSection.browseOrder.map { section ->
                SectionSearchMatch(
                    section,
                    stringResource(section.titleRes),
                    stringResource(section.searchTermsRes),
                    stringResource(section.descriptionRes)
                )
            }.filter { (_, title, terms, description) ->
                tokens.all { token ->
                    title.contains(token, ignoreCase = true) ||
                        terms.contains(token, ignoreCase = true) ||
                        description.contains(token, ignoreCase = true)
                }
            }
        }

        val optionMatches = if (tokens.isEmpty()) {
            emptyList()
        } else {
            SettingsSearchCatalog.available(
                gamificationEnabled = gamificationEnabled,
                analyticsConfigured = analyticsConfigured,
                spotifyConnected = spotifyConnected,
                spotifyAccountLoaded = spotifyAccountLoaded
            ).map { entry ->
                Triple(
                    entry,
                    stringResource(entry.titleRes),
                    entry.subtitleRes?.let { stringResource(it) }.orEmpty()
                )
            }.filter { (_, title, subtitle) ->
                tokens.all { token ->
                    title.contains(token, ignoreCase = true) ||
                        subtitle.contains(token, ignoreCase = true)
                }
            }
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = TempoSpacing.small,
                    bottom =
                    TempoSpacing.section +
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
                modifier = Modifier
                    .widthIn(max = TempoSettingsTokens.maxWidth)
                    .fillMaxWidth()

            ) {
                if (tokens.isEmpty()) {
                    item(key = "settings-destinations") {
                        SettingsHomeTiles(
                            runtime,
                            language,
                            version,
                            backup,
                            lastFmConnected,
                            onSectionSelected,
                            onNavigate
                        )
                    }
                } else {
                    itemsIndexed(
                        items = directMatches,
                        key = { _, (destination, _, _) -> "destination-${destination.name}" }
                    ) { index, (destination, title, subtitle) ->
                        SettingsNavigationRow(
                            index = index,
                            count = directMatches.size,
                            title = title,
                            subtitle = subtitle,
                            onClick = { onNavigate(destination) }
                        )
                    }
                    itemsIndexed(
                        items = optionMatches,
                        key = { _, (entry, _, _) ->
                            "setting-${entry.section.name}-${entry.titleRes}"
                        }
                    ) { index, (entry, title, subtitle) ->
                        val sectionName = stringResource(entry.section.titleRes)
                        SettingsNavigationRow(
                            index = index,
                            count = optionMatches.size,
                            title = title,
                            subtitle = if (subtitle.isBlank()) {
                                sectionName
                            } else {
                                stringResource(R.string.settings_breadcrumb, sectionName, subtitle)
                            },
                            onClick = {
                                when (entry.titleRes) {
                                    R.string.settings_spotify_service_title,
                                    R.string.settings_spotify_client_id_label,
                                    R.string.settings_spotify_history_verification -> onSpotify()
                                    else -> onSettingSelected(entry.group)
                                }
                            }
                        )
                    }
                    itemsIndexed(
                        items = sectionMatches,
                        key = { _, (section, _, _) -> "section-${section.name}" }
                    ) { index, (section, title, _, description) ->
                        SettingsNavigationRow(
                            index = index,
                            count = sectionMatches.size,
                            title = title,
                            subtitle = description,
                            icon = section.icon,
                            onClick = { onSectionSelected(section) }
                        )
                    }
                    if (directMatches.isEmpty() && sectionMatches.isEmpty() &&
                        optionMatches.isEmpty()
                    ) {
                        item(key = "settings-search-empty") {
                            Text(
                                text = stringResource(R.string.settings_search_empty),
                                modifier = Modifier.padding(TempoSpacing.large),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class SectionSearchMatch(
    val section: SettingsSection,
    val title: String,
    val terms: String,
    val description: String
)

@Composable
private fun SettingsNavigationRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val outer = MaterialTheme.shapes.extraLarge
    val inner = MaterialTheme.shapes.small
    val shape = outer.copy(
        topStart = if (index == 0) outer.topStart else inner.topStart,
        topEnd = if (index == 0) outer.topEnd else inner.topEnd,
        bottomStart = if (index == count - 1) outer.bottomStart else inner.bottomStart,
        bottomEnd = if (index == count - 1) outer.bottomEnd else inner.bottomEnd
    )
    TempoSettingsRow(
        modifier = Modifier.padding(horizontal = TempoSpacing.large)
            .padding(
                bottom = if (index ==
                    count - 1
                ) {
                    TempoSpacing.small
                } else {
                    TempoSettingsTokens.seam
                }
            ).clip(shape),
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        leading = if (icon == null) {
            null
        } else {
            { Icon(icon, contentDescription = null) }
        },
        trailing = {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = null,
                modifier = Modifier.size(TempoSpacing.large)
            )
        }
    )
}

@Composable
private fun SettingsHomeTiles(
    runtime: SettingsRuntimeStatus,
    language: String,
    version: String,
    backup: BackupSettings,
    lastFmConnected: Boolean,
    onSection: (SettingsSection) -> Unit,
    onNavigate: (SettingsDestination) -> Unit
) {
    val context = LocalContext.current
    val health = runtime.trackingHeartbeat?.health(
        runtime.notificationListenerGranted,
        runtime.trackingStatusCheckedAt
    )
    val activity = health?.activity()
    val (status, label) = activityStatus(activity)
    val tracking = SettingsSection.TRACKING
    val signal = if (health == null) {
        stringResource(R.string.ui_loading)
    } else {
        stringResource(
            R.string.settings_last_activity_summary,
            playerActivityLabel(health.lastPlayerSignalAgeMs)
        )
    }
    val entries = listOf(
        TempoSettingsDestination(
            stringResource(R.string.appearance_title),
            presetLabel(LocalTempoAppearance.current.preset),
            Icons.Rounded.Palette,
            { onNavigate(SettingsDestination.APPEARANCE) },
            TempoTileTone.SKY
        )
    ) + SettingsSection.browseOrder.filterNot { it == tracking }.map { section ->
        val summary = when (section) {
            SettingsSection.GENERAL -> language.ifBlank { stringResource(section.descriptionRes) }
            SettingsSection.CONNECTIONS -> when {
                runtime.spotifyConnected && lastFmConnected -> stringResource(
                    R.string.settings_both_connected
                )
                runtime.spotifyConnected -> stringResource(R.string.settings_spotify_active)
                lastFmConnected -> stringResource(R.string.settings_lastfm_active)
                else -> stringResource(R.string.settings_no_accounts)
            }
            SettingsSection.DATA -> stringResource(backup.statusLabel())
            SettingsSection.ABOUT -> stringResource(R.string.settings_version_summary, version)
            else -> stringResource(section.descriptionRes)
        }
        TempoSettingsDestination(stringResource(section.titleRes), summary, section.icon, {
            onSection(section)
        }, section.tone)
    }
    TempoSettingsBento(
        tracking = TempoSettingsDestination(
            stringResource(
                tracking.titleRes
            ),
            signal,
            tracking.icon,
            {
                onSection(tracking)
            },
            tracking.tone
        ),
        status = status,
        label = label,
        destinations = entries,
        fixLabel = stringResource(R.string.settings_fix),
        onFix = when (activity) {
            PlayerActivity.ACCESS_REQUIRED -> (
                {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        )
                    } catch (_: android.content.ActivityNotFoundException) {
                        onSection(tracking)
                    }
                }
                )
            PlayerActivity.POSSIBLE_OUTAGE -> (
                {
                    onNavigate(
                        if (runtime.isXiaomiDevice) {
                            SettingsDestination.BACKGROUND_PROTECTION
                        } else {
                            SettingsDestination.YOUR_DATA
                        }
                    )
                }
                )
            else -> null
        }
    )
}

internal fun BackupSettings.statusLabel(): Int = if (!isGoogleDriveEnabled) {
    R.string.settings_backup_overview_disabled
} else {
    when (lastBackupStatus) {
        BackupStatus.NEVER -> R.string.settings_backup_overview_never
        BackupStatus.SUCCESS -> R.string.settings_backup_overview_success
        BackupStatus.FAILED -> R.string.settings_backup_overview_failed
        BackupStatus.IN_PROGRESS -> R.string.settings_backup_overview_running
    }
}
