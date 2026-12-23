package me.avinas.tempo.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import java.util.Date
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.service.SpotifyBroadcastPresence
import me.avinas.tempo.service.TrackingServiceHeartbeat
import me.avinas.tempo.utils.OemBackgroundHelper

@Composable
internal fun TrackingSettingsSection(
    state: LazyListState,
    uiState: SettingsUiState,
    onLowBatteryPause: (Boolean) -> Unit,
    onMergeVersions: (Boolean) -> Unit,
    onToggleFilterPodcasts: (Boolean) -> Unit,
    onToggleFilterAudiobooks: (Boolean) -> Unit,
    onToggleExtendedAudioAnalysis: (Boolean) -> Unit,
    onToggleAudioWifiOnly: (Boolean) -> Unit,
    spotifyBroadcastEnabled: Boolean,
    onSpotifyBroadcastEnabledChange: (Boolean) -> Unit,
    notificationListenerGranted: Boolean,
    trackingHeartbeat: TrackingServiceHeartbeat.Snapshot?,
    trackingStatusCheckedAt: Long,
    batteryLevel: Int,
    isXiaomiDevice: Boolean,
    autostartState: OemBackgroundHelper.AutostartState,
    onNavigate: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    SettingsSectionList(
        state = state,
        section = SettingsSection.TRACKING,
        subtitle = playerActivityLabel(
            trackingHeartbeat?.health(
                notificationListenerGranted,
                trackingStatusCheckedAt
            )?.lastPlayerSignalAgeMs
        ),
        modifier = modifier
    ) {
        item(key = SettingsGroup.TRACKING_SOURCE.itemKey) {
            val trackingHealth = trackingHeartbeat?.health(
                notificationListenerGranted,
                trackingStatusCheckedAt
            )
            val listenerStatus = stringResource(
                when (trackingHealth?.listenerState) {
                    null -> R.string.ui_loading
                    TrackingListenerState.PERMISSION_REQUIRED ->
                        R.string.settings_health_permission_required
                    TrackingListenerState.WAITING -> R.string.settings_health_waiting
                    TrackingListenerState.STALE -> R.string.settings_health_stale
                    TrackingListenerState.CONNECTED -> R.string.settings_health_connected
                }
            )

            TempoSettingsHeading(
                stringResource(R.string.settings_tracking_access_status),
                first = true
            )
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_health_listener),
                    subtitle = listenerStatus,
                    showArrow = false
                )

                val (status, label) = activityStatus(trackingHealth?.activity())
                me.avinas.tempo.designsystem.TempoSettingsRow(
                    title = stringResource(R.string.settings_health_last_signal),
                    subtitle = if (trackingHealth ==
                        null
                    ) {
                        stringResource(R.string.ui_loading)
                    } else {
                        playerActivityLabel(trackingHealth.lastPlayerSignalAgeMs)
                    },
                    trailing = { me.avinas.tempo.designsystem.TempoStatusChip(status, label) }
                )
                trackingHealth?.listenerGap?.let { gap ->
                    val format = DateFormat.getDateFormat(context)
                    val time = DateFormat.getTimeFormat(context)
                    fun formatTime(ms: Long): String {
                        val date = Date(ms)
                        return resources.getString(
                            R.string.settings_health_gap_datetime,
                            format.format(date),
                            time.format(date)
                        )
                    }

                    TempoSettingsOption(
                        title = stringResource(R.string.settings_health_last_disconnection),
                        subtitle = if (gap.reconnectedAtMs == null) {
                            stringResource(
                                R.string.settings_health_gap_active,
                                formatTime(gap.disconnectedAtMs)
                            )
                        } else {
                            stringResource(
                                R.string.settings_health_gap_closed,
                                formatTime(gap.disconnectedAtMs),
                                formatTime(gap.reconnectedAtMs)
                            )
                        },
                        showArrow = false
                    )
                }

                TempoSettingsOption(
                    title = stringResource(R.string.settings_manage_permissions),
                    subtitle = stringResource(R.string.settings_tracking_access_title) + " · " +
                        stringResource(
                            if (notificationListenerGranted) {
                                R.string.settings_tracking_access_granted
                            } else {
                                R.string.settings_tracking_access_missing
                            }
                        ),
                    onClick = {
                        try {
                            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            context.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(
                                context,
                                resources.getString(
                                    R.string.settings_notification_settings_error
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_manage_apps),
                    subtitle = stringResource(R.string.settings_manage_apps_desc),
                    onClick = { onNavigate(SettingsDestination.SUPPORTED_APPS) }
                )

                TempoSettingsToggle(
                    title = stringResource(R.string.settings_pause_tracking_low_battery),
                    subtitle = if (uiState.pauseTrackingOnLowBattery) {
                        stringResource(
                            R.string.settings_pause_tracking_power_aware_desc,
                            batteryLevel
                        )
                    } else {
                        stringResource(R.string.settings_pause_tracking_off_desc)
                    },
                    checked = uiState.pauseTrackingOnLowBattery,
                    onCheckedChange = onLowBatteryPause
                )
            }

            if (isXiaomiDevice) {
                TempoSettingsHeading(stringResource(R.string.settings_background_protection))
                TempoSettingsGroup {
                    TempoSettingsOption(
                        title = if (autostartState == OemBackgroundHelper.AutostartState.DISABLED) {
                            stringResource(R.string.settings_configure_required)
                        } else {
                            stringResource(R.string.settings_xiaomi_settings)
                        },
                        subtitle = stringResource(R.string.settings_prevent_killed),
                        onClick = { onNavigate(SettingsDestination.BACKGROUND_PROTECTION) }
                    )
                }
            }
        }

        item(key = SettingsGroup.TRACKING_FILTERING.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_content_filtering))
            TempoSettingsGroup {
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_spotify_device_broadcasts),
                    subtitle = stringResource(R.string.settings_spotify_device_broadcasts_desc),
                    checked = spotifyBroadcastEnabled,
                    onCheckedChange = { enabled ->
                        SpotifyBroadcastPresence.setEnabled(context, enabled)
                        onSpotifyBroadcastEnabledChange(enabled)
                    }
                )

                TempoSettingsToggle(
                    title = stringResource(R.string.settings_smart_merge),
                    subtitle = stringResource(R.string.settings_smart_merge_desc),
                    checked = uiState.mergeAlternateVersions,
                    onCheckedChange = onMergeVersions
                )
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_filter_podcasts),
                    subtitle = stringResource(R.string.settings_filter_podcasts_desc),
                    checked = uiState.filterPodcasts,
                    onCheckedChange = onToggleFilterPodcasts
                )

                TempoSettingsToggle(
                    title = stringResource(R.string.settings_filter_audiobooks),
                    subtitle = stringResource(R.string.settings_filter_audiobooks_desc),
                    checked = uiState.filterAudiobooks,
                    onCheckedChange = onToggleFilterAudiobooks
                )
            }
        }

        item(key = SettingsGroup.TRACKING_STATISTICS.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_advanced_stats))
            me.avinas.tempo.designsystem.TempoStatusChip(
                me.avinas.tempo.designsystem.TempoStatus.INFO,
                stringResource(R.string.settings_experimental),
                modifier = Modifier.padding(
                    bottom = me.avinas.tempo.designsystem.TempoSpacing.small
                )
            )
            TempoSettingsGroup {
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_extended_audio),
                    subtitle = stringResource(R.string.settings_extended_audio_desc),
                    checked = uiState.extendedAudioAnalysisEnabled,
                    onCheckedChange = onToggleExtendedAudioAnalysis
                )
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_audio_wifi_only),
                    subtitle = stringResource(R.string.settings_audio_wifi_only_desc),
                    checked = uiState.audioWifiOnly,
                    onCheckedChange = onToggleAudioWifiOnly,
                    enabled = uiState.extendedAudioAnalysisEnabled
                )
            }
        }
    }
}
