package me.avinas.tempo.diagnostics

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.metrics.performance.JankStats
import me.avinas.tempo.MainActivity

internal class JankLoggingCallbacks : Application.ActivityLifecycleCallbacks {
    private val trackers = mutableMapOf<Activity, JankStats>()

    override fun onActivityResumed(activity: Activity) {
        if (activity !is MainActivity || activity.window.peekDecorView() == null) return

        trackers.getOrPut(activity) {
            var lastLogTime = -LOG_INTERVAL_MS
            JankStats.createAndTrack(activity.window) { frame ->
                val now = SystemClock.uptimeMillis()
                if (frame.isJank && now - lastLogTime >= LOG_INTERVAL_MS) {
                    lastLogTime = now
                    val frameDurationMs = frame.frameDurationUiNanos / NANOS_PER_MILLISECOND
                    Log.d(TAG, "Janky UI frame: ${frameDurationMs}ms")
                }
            }
        }.isTrackingEnabled = true
    }

    override fun onActivityPaused(activity: Activity) {
        trackers[activity]?.isTrackingEnabled = false
    }

    override fun onActivityDestroyed(activity: Activity) {
        trackers.remove(activity)?.isTrackingEnabled = false
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    private companion object {
        const val TAG = "TempoJank"
        const val LOG_INTERVAL_MS = 5_000L
        const val NANOS_PER_MILLISECOND = 1_000_000L
    }
}
