package me.avinas.tempo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoStatus

@Composable
internal fun playerActivityLabel(ageMs: Long?): String {
    if (ageMs == null) return stringResource(R.string.settings_health_no_signal)
    val minutes = ageMs / 60000L
    return when {
        minutes >= 1440L -> stringResource(R.string.settings_days_ago, minutes / 1440L)
        minutes >= 60L && minutes % 60L != 0L ->
            stringResource(R.string.settings_hours_minutes_ago, minutes / 60L, minutes % 60L)
        minutes >= 60L -> stringResource(R.string.settings_hours_ago, minutes / 60L)
        minutes > 0L -> stringResource(R.string.settings_min_ago, minutes)
        else -> stringResource(R.string.settings_health_just_now)
    }
}

@Composable
internal fun activityStatus(activity: PlayerActivity?): Pair<TempoStatus, String> =
    when (activity) {
        PlayerActivity.ACCESS_REQUIRED ->
            TempoStatus.ERROR to
                stringResource(R.string.settings_access_needed)
        PlayerActivity.POSSIBLE_OUTAGE ->
            TempoStatus.WARNING to
                stringResource(R.string.settings_possible_outage)
        PlayerActivity.ACTIVE ->
            TempoStatus.OK to
                stringResource(R.string.settings_listener_connected)
        PlayerActivity.IDLE -> TempoStatus.IDLE to stringResource(R.string.settings_idle)
        null -> TempoStatus.UNKNOWN to stringResource(R.string.ui_loading)
    }
