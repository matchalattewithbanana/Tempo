package me.avinas.tempo.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import me.avinas.tempo.utils.BatteryCriticalTransitions
import me.avinas.tempo.utils.BatteryUtils

/** Service-owned receiver; updates the shared cache and emits only real policy transitions. */
class BatteryStateReceiver(private val onCriticalChanged: () -> Unit) : BroadcastReceiver() {
    private val transitions = BatteryCriticalTransitions(BatteryUtils.CRITICAL_BATTERY_LEVEL)
    private var ready = false

    fun markReady(context: Context) {
        transitions.observe(BatteryUtils.snapshot(context, forceRefresh = true))
        ready = true
    }

    override fun onReceive(context: Context, intent: Intent) {
        val power = BatteryUtils.observeBroadcast(context, intent)
        if (!ready) return
        if (transitions.observe(power) != null) onCriticalChanged()
    }
}
