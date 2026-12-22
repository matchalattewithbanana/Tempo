package me.avinas.tempo.ui.settings

import me.avinas.tempo.service.TrackingServiceHeartbeat

/** A heartbeat proves recent service activity, not that any listening event was saved. */
internal enum class TrackingListenerState {
    PERMISSION_REQUIRED,
    WAITING,
    STALE,
    CONNECTED
}

internal data class TrackingHealthOverview(
    val listenerState: TrackingListenerState,
    val lastPlayerSignalAgeMs: Long?,
    val listenerGap: TrackingListenerGap?
)

internal data class TrackingListenerGap(val disconnectedAtMs: Long, val reconnectedAtMs: Long?)

/** Pure interpretation of persisted listener/callback timestamps; no track metadata is read. */
internal fun evaluateTrackingHealth(
    permissionGranted: Boolean,
    listenerConnected: Boolean,
    lastHeartbeatAtMs: Long,
    lastNotificationCallbackAtMs: Long,
    lastMediaSessionCallbackAtMs: Long,
    nowMs: Long,
    lastListenerConnectedAtMs: Long = 0L,
    lastListenerDisconnectedAtMs: Long = 0L
): TrackingHealthOverview {
    val heartbeatAge = ageAt(nowMs, lastHeartbeatAtMs)
    val status = when {
        !permissionGranted -> TrackingListenerState.PERMISSION_REQUIRED
        !listenerConnected -> TrackingListenerState.WAITING
        heartbeatAge == null || heartbeatAge > TrackingServiceHeartbeat.HEARTBEAT_STALE_MS ->
            TrackingListenerState.STALE
        else -> TrackingListenerState.CONNECTED
    }
    val latestSignal = maxOf(lastNotificationCallbackAtMs, lastMediaSessionCallbackAtMs)
    val listenerGap = if (permissionGranted && ageAt(nowMs, lastListenerDisconnectedAtMs) != null) {
        val reconnected = lastListenerConnectedAtMs.takeIf {
            it in lastListenerDisconnectedAtMs..nowMs
        }
        if (reconnected != null || !listenerConnected) {
            TrackingListenerGap(lastListenerDisconnectedAtMs, reconnected)
        } else {
            null
        }
    } else {
        null
    }
    return TrackingHealthOverview(
        listenerState = status,
        lastPlayerSignalAgeMs = ageAt(nowMs, latestSignal),
        listenerGap = listenerGap
    )
}

private fun ageAt(nowMs: Long, eventAtMs: Long): Long? =
    if (eventAtMs <= 0L || eventAtMs > nowMs) null else nowMs - eventAtMs

internal enum class PlayerActivity { ACTIVE, IDLE, POSSIBLE_OUTAGE, ACCESS_REQUIRED }

internal fun TrackingHealthOverview.activity(): PlayerActivity = when {
    listenerState == TrackingListenerState.PERMISSION_REQUIRED -> PlayerActivity.ACCESS_REQUIRED
    listenerState != TrackingListenerState.CONNECTED -> PlayerActivity.POSSIBLE_OUTAGE
    lastPlayerSignalAgeMs == null ||
        lastPlayerSignalAgeMs >= TrackingServiceHeartbeat.HEARTBEAT_INTERVAL_MS ->
        PlayerActivity.IDLE
    else -> PlayerActivity.ACTIVE
}

internal fun TrackingServiceHeartbeat.Snapshot.health(granted: Boolean, now: Long) =
    evaluateTrackingHealth(
        granted,
        listenerConnected,
        lastServiceAliveAt,
        lastNotificationCallbackAt,
        lastMediaSessionCallbackAt,
        now,
        lastListenerConnectedAt,
        lastListenerDisconnectedAt
    )
