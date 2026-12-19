package me.avinas.tempo.utils

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.util.Log

/** Shared power-aware battery readings. One bounded cache for level and external power. */
object BatteryUtils {
    private const val TAG = "BatteryUtils"
    const val CRITICAL_BATTERY_LEVEL = 20
    const val LOW_BATTERY_LEVEL = 30
    private const val BATTERY_CHECK_INTERVAL_MS = 2 * 60 * 1000L
    private var cached = BatteryPowerState(100, false)
    private var lastBatteryCheckTime: Long? = null

    @Synchronized
    fun snapshot(
        context: Context,
        forceRefresh: Boolean = false,
        maxAgeMs: Long = BATTERY_CHECK_INTERVAL_MS
    ): BatteryPowerState {
        val now = SystemClock.elapsedRealtime()
        val checked = lastBatteryCheckTime
        if (forceRefresh || checked == null || now - checked >= maxAgeMs) {
            try {
                val sticky = context.registerReceiver(
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                )
                if (sticky != null) {
                    cached = read(sticky)
                } else {
                    val manager = context.getSystemService(
                        Context.BATTERY_SERVICE
                    ) as? BatteryManager
                    val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    if (level != null && level in 0..100) cached = cached.copy(level = level)
                }
                lastBatteryCheckTime = now
            } catch (error: Exception) {
                Log.w(TAG, "Unable to refresh battery state", error)
                // Retain the last valid reading instead of mistaking an invalid capacity for zero.
                lastBatteryCheckTime = now
            }
        }
        return cached
    }

    private fun read(intent: Intent): BatteryPowerState {
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return BatteryPowerState.fromReading(
            intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1),
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL,
            cached
        )
    }

    /** Explicit plug/unplug events take precedence over a potentially lagging sticky reading. */
    @Synchronized
    fun observeBroadcast(context: Context, intent: Intent): BatteryPowerState {
        cached = when (intent.action) {
            Intent.ACTION_BATTERY_CHANGED -> read(intent)
            Intent.ACTION_POWER_CONNECTED -> snapshot(
                context,
                forceRefresh = true
            ).copy(externallyPowered = true)
            Intent.ACTION_POWER_DISCONNECTED -> snapshot(
                context,
                forceRefresh = true
            ).copy(externallyPowered = false)
            else -> snapshot(context, forceRefresh = true)
        }
        lastBatteryCheckTime = SystemClock.elapsedRealtime()
        return cached
    }

    fun getBatteryLevel(context: Context, forceRefresh: Boolean = false): Int =
        snapshot(context, forceRefresh).level

    fun isCriticalBattery(context: Context, forceRefresh: Boolean = false): Boolean =
        snapshot(context, forceRefresh).isCritical(CRITICAL_BATTERY_LEVEL)

    fun isLowBattery(context: Context, forceRefresh: Boolean = false): Boolean =
        snapshot(context, forceRefresh).isCritical(LOW_BATTERY_LEVEL)

    fun isHealthyBattery(context: Context, forceRefresh: Boolean = false): Boolean =
        !isLowBattery(context, forceRefresh)

    fun isCharging(context: Context): Boolean = snapshot(context).externallyPowered

    @Synchronized
    fun invalidateCache() {
        lastBatteryCheckTime = null
    }
}
