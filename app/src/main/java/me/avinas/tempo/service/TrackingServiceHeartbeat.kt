package me.avinas.tempo.service

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn

/**
 * Lightweight process-independent heartbeat for the notification listener.
 *
 * WorkManager cannot ask a NotificationListenerService instance whether it is
 * bound. Persisting these timestamps lets the health worker distinguish
 * "permission is enabled" from "the listener is actually alive".
 */
object TrackingServiceHeartbeat {
    private const val PREFS_NAME = "tempo_tracking_service_heartbeat"

    private const val KEY_RECENT_GAPS = "recent_listener_gaps"
    private const val KEY_LISTENER_CONNECTED = "listener_connected"
    private const val KEY_LAST_SERVICE_CREATED_AT = "last_service_created_at"
    private const val KEY_LAST_SERVICE_ALIVE_AT = "last_service_alive_at"
    private const val KEY_LAST_LISTENER_CONNECTED_AT = "last_listener_connected_at"
    private const val KEY_LAST_LISTENER_DISCONNECTED_AT = "last_listener_disconnected_at"
    private const val KEY_LAST_NOTIFICATION_CALLBACK_AT = "last_notification_callback_at"
    private const val KEY_LAST_MEDIA_SESSION_CALLBACK_AT = "last_media_session_callback_at"
    private const val KEY_LAST_REBIND_REQUESTED_AT = "last_rebind_requested_at"

    internal const val CALLBACK_WRITE_INTERVAL_MS = 30_000L
    const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L
    const val HEARTBEAT_STALE_MS = 30 * 60 * 1000L
    const val DISCONNECTED_GRACE_MS = 60 * 1000L
    const val FORCE_RESTART_AFTER_REBIND_MS = 10 * 60 * 1000L

    @Synchronized
    fun markServiceCreated(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putBoolean(KEY_LISTENER_CONNECTED, false)
            .putLong(KEY_LAST_SERVICE_CREATED_AT, now)
            .putLong(KEY_LAST_SERVICE_ALIVE_AT, now)
            .apply()
    }

    @Synchronized
    fun markServiceAlive(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong(KEY_LAST_SERVICE_ALIVE_AT, now)
            .apply()
    }

    @Synchronized
    fun markListenerConnected(context: Context, now: Long = System.currentTimeMillis()) {
        val store = prefs(context)
        val gaps = recentGaps(store)
        val edit = store.edit()
        if (gaps.firstOrNull()?.end == null && gaps.isNotEmpty()) {
            val current = gaps.first()
            edit.putString(
                KEY_RECENT_GAPS,
                encode(listOf(current.copy(end = maxOf(now, current.start))) + gaps.drop(1))
            )
        }
        edit.putBoolean(KEY_LISTENER_CONNECTED, true)
            .putLong(KEY_LAST_LISTENER_CONNECTED_AT, now)
            .putLong(KEY_LAST_SERVICE_ALIVE_AT, now)
            .apply()
    }

    @Synchronized
    fun markListenerDisconnected(context: Context, now: Long = System.currentTimeMillis()) {
        val store = prefs(context)
        val edit = store.edit()
            .putBoolean(KEY_LISTENER_CONNECTED, false)
            .putLong(KEY_LAST_SERVICE_ALIVE_AT, now)
        if (store.getBoolean(KEY_LISTENER_CONNECTED, false)) {
            edit.putLong(KEY_LAST_LISTENER_DISCONNECTED_AT, now)
            edit.putString(KEY_RECENT_GAPS, encode(listOf(Gap(now, null)) + recentGaps(store)))
        }
        edit.apply()
    }

    internal data class Gap(val start: Long, val end: Long?)

    internal fun encode(gaps: List<Gap>) = gaps.take(20).joinToString(",") {
        "${it.start}:${it.end ?: 0L}"
    }

    internal fun decode(value: String): List<Gap> = value.split(',').take(20).mapNotNull { row ->
        val start = row.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
        val end = row.substringAfter(':', "").toLongOrNull() ?: return@mapNotNull null
        if (start <= 0L || (end != 0L && end < start)) return@mapNotNull null
        Gap(start, end.takeIf { it > 0L })
    }

    private fun recentGaps(store: SharedPreferences): List<Gap> {
        store.getString(KEY_RECENT_GAPS, null)?.let { return decode(it) }
        val start = store.getLong(KEY_LAST_LISTENER_DISCONNECTED_AT, 0L)
        if (start <= 0L) return emptyList()
        val end = store.getLong(KEY_LAST_LISTENER_CONNECTED_AT, 0L).takeIf { it >= start }
        if (end == null && store.getBoolean(KEY_LISTENER_CONNECTED, false)) return emptyList()
        return listOf(Gap(start, end))
    }

    internal fun observeGaps(context: Context) = callbackFlow {
        val store = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_RECENT_GAPS || key == null) trySend(recentGaps(store))
        }
        store.registerOnSharedPreferenceChangeListener(listener)
        trySend(recentGaps(store))
        awaitClose { store.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().flowOn(Dispatchers.IO)

    fun markNotificationCallback(context: Context, now: Long = System.currentTimeMillis()) =
        markCallback(context, KEY_LAST_NOTIFICATION_CALLBACK_AT, now)

    fun markMediaSessionCallback(context: Context, now: Long = System.currentTimeMillis()) =
        markCallback(context, KEY_LAST_MEDIA_SESSION_CALLBACK_AT, now)

    // These timestamps are sampled diagnostic evidence, not playback records. Keep
    // creation, bind, disconnect, rebind and periodic liveness writes immediate.
    @Synchronized
    private fun markCallback(context: Context, key: String, now: Long) {
        val store = prefs(context)
        val boundary = maxOf(
            store.getLong(KEY_LAST_SERVICE_CREATED_AT, 0L),
            store.getLong(KEY_LAST_LISTENER_CONNECTED_AT, 0L)
        )
        if (!shouldWriteCallback(store.getLong(key, 0L), boundary, now)) return
        store.edit()
            .putLong(key, now)
            .putLong(KEY_LAST_SERVICE_ALIVE_AT, now)
            .apply()
    }

    internal fun shouldWriteCallback(previous: Long, lifecycleBoundary: Long, now: Long): Boolean =
        previous <= 0L || previous < lifecycleBoundary || now < previous ||
            now - previous >= CALLBACK_WRITE_INTERVAL_MS

    @Synchronized
    fun markRebindRequested(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong(KEY_LAST_REBIND_REQUESTED_AT, now)
            .apply()
    }

    @Synchronized
    fun snapshot(context: Context): Snapshot {
        val prefs = prefs(context)
        return Snapshot(
            listenerConnected = prefs.getBoolean(KEY_LISTENER_CONNECTED, false),
            lastServiceCreatedAt = prefs.getLong(KEY_LAST_SERVICE_CREATED_AT, 0L),
            lastServiceAliveAt = prefs.getLong(KEY_LAST_SERVICE_ALIVE_AT, 0L),
            lastListenerConnectedAt = prefs.getLong(KEY_LAST_LISTENER_CONNECTED_AT, 0L),
            lastListenerDisconnectedAt = prefs.getLong(KEY_LAST_LISTENER_DISCONNECTED_AT, 0L),
            lastNotificationCallbackAt = prefs.getLong(KEY_LAST_NOTIFICATION_CALLBACK_AT, 0L),
            lastMediaSessionCallbackAt = prefs.getLong(KEY_LAST_MEDIA_SESSION_CALLBACK_AT, 0L),
            lastRebindRequestedAt = prefs.getLong(KEY_LAST_REBIND_REQUESTED_AT, 0L)
        )
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class Snapshot(
        val listenerConnected: Boolean,
        val lastServiceCreatedAt: Long,
        val lastServiceAliveAt: Long,
        val lastListenerConnectedAt: Long,
        val lastListenerDisconnectedAt: Long,
        val lastNotificationCallbackAt: Long,
        val lastMediaSessionCallbackAt: Long,
        val lastRebindRequestedAt: Long
    ) {
        fun hasEverStarted(): Boolean = lastServiceCreatedAt > 0L || lastServiceAliveAt > 0L

        fun shouldRequestRebind(now: Long = System.currentTimeMillis()): Boolean {
            if (!hasEverStarted()) return true

            val aliveIsFresh = lastServiceAliveAt > 0L &&
                now - lastServiceAliveAt in 0L..HEARTBEAT_STALE_MS
            // A foreground service can remain alive after its notification listener binder dies.
            // Do not mistake that process heartbeat for an active listener connection.
            val connectedThisLifetime = listenerConnected &&
                lastListenerConnectedAt >= lastServiceCreatedAt &&
                lastListenerConnectedAt > lastListenerDisconnectedAt
            if (!connectedThisLifetime &&
                now - lastServiceCreatedAt > DISCONNECTED_GRACE_MS
            ) {
                return true
            }

            return !aliveIsFresh
        }

        fun shouldForceRestartAfterRebind(now: Long = System.currentTimeMillis()): Boolean {
            // The service's periodic "alive" heartbeat is not proof that rebind worked.
            // Only a NEW onListenerConnected callback can clear the failed-rebind condition.
            val reconnected = listenerConnected &&
                lastListenerConnectedAt >= lastRebindRequestedAt &&
                lastListenerConnectedAt >= lastServiceCreatedAt &&
                lastListenerConnectedAt > lastListenerDisconnectedAt
            return lastRebindRequestedAt > 0L &&
                !reconnected &&
                now - lastRebindRequestedAt >= FORCE_RESTART_AFTER_REBIND_MS
        }
    }
}
