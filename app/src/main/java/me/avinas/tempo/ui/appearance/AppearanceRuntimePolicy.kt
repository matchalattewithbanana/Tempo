package me.avinas.tempo.ui.appearance

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Pure policy, independently testable without a renderer or Android device. */
data class AppearanceRuntimePolicy(
    val reduceMotion: Boolean = false,
    val solidSurfaces: Boolean = false,
    val allowArtworkAccent: Boolean = true,
    val allowArtworkBackdrop: Boolean = true,
    val allowAmbientAnimation: Boolean = false,
    val allowSensorTilt: Boolean = false,
    val allowListEntranceMotion: Boolean = false
) {
    companion object {
        fun resolve(
            settings: AppearanceSettings,
            systemAnimationsEnabled: Boolean,
            powerSave: Boolean,
            lowRam: Boolean,
            thermalLimited: Boolean,
            foreground: Boolean
        ): AppearanceRuntimePolicy {
            val constrained = powerSave || thermalLimited || !foreground ||
                (settings.adaptiveEffects && lowRam)
            // User-facing "adaptive" can relax static visual compromises,
            // never the hard safety gate for continuous/sensor/list effects.
            val extrasSafe = systemAnimationsEnabled && !settings.reduceMotion &&
                !powerSave && !thermalLimited && !lowRam && foreground
            return AppearanceRuntimePolicy(
                reduceMotion = settings.reduceMotion || !systemAnimationsEnabled || constrained,
                solidSurfaces = settings.surface == AppearanceSurface.SOLID || constrained,
                allowArtworkAccent = !constrained,
                allowArtworkBackdrop = !constrained && settings.surface != AppearanceSurface.SOLID,
                allowAmbientAnimation = settings.ambientAnimation && extrasSafe,
                allowSensorTilt = settings.sensorTilt && extrasSafe,
                allowListEntranceMotion = settings.listEntranceMotion && extrasSafe
            )
        }
    }
}
val LocalAppearanceRuntimePolicy = staticCompositionLocalOf { AppearanceRuntimePolicy() }

// Deterministic renderer policy for previews/tests that cannot access Android system services.
// Normal app composition never supplies this override.
internal val LocalAppearanceRuntimePolicyOverride =
    staticCompositionLocalOf<AppearanceRuntimePolicy?> { null }

@Composable
fun rememberAppearanceRuntimePolicy(settings: AppearanceSettings): AppearanceRuntimePolicy {
    LocalAppearanceRuntimePolicyOverride.current?.let { return it }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val power =
        remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val lowRam = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    }
    var powerSave by remember { mutableStateOf(power.isPowerSaveMode) }
    var animations by remember(context) { mutableStateOf(systemMotionEnabled(context)) }
    var thermal by remember { mutableStateOf(false) }
    var foreground by remember(owner) {
        mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(context, owner, power) {
        fun refresh() {
            powerSave = power.isPowerSaveMode
            animations = systemMotionEnabled(context)
            foreground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (Build.VERSION.SDK_INT >= 29) {
                thermal = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = refresh()
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val observer = LifecycleEventObserver { _, _ -> refresh() }
        owner.lifecycle.addObserver(observer)
        // Accessibility settings can change while this window remains resumed.
        // Read the actual scale rather than relying on notification ordering
        // between our observer and ValueAnimator's own cached scale.
        val animationObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                animations = systemMotionEnabled(context)
            }
        }
        val resolver = context.contentResolver
        val observingScale = try {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                animationObserver
            )
            true
        } catch (_: SecurityException) {
            false // Lifecycle and power callbacks remain available.
        }
        refresh()
        onDispose {
            if (observingScale) resolver.unregisterContentObserver(animationObserver)
            owner.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    if (Build.VERSION.SDK_INT >= 29) {
        DisposableEffect(power) {
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                thermal = status >= PowerManager.THERMAL_STATUS_MODERATE
            }
            power.addThermalStatusListener(context.mainExecutor, listener)
            onDispose { power.removeThermalStatusListener(listener) }
        }
    }
    return AppearanceRuntimePolicy.resolve(
        settings,
        animations,
        powerSave,
        lowRam,
        thermal,
        foreground
    )
}

/** Power and thermal restrictions are applied separately by the runtime policy. */
private fun systemMotionEnabled(context: Context): Boolean {
    val fallback = ValueAnimator.areAnimatorsEnabled()
    return try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            if (fallback) 1f else 0f
        ) > 0f
    } catch (_: SecurityException) {
        fallback
    }
}
