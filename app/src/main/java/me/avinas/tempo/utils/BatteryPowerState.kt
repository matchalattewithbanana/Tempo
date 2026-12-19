package me.avinas.tempo.utils

/** A single battery reading; external power is safe even during an adaptive charging hold. */
data class BatteryPowerState(val level: Int, val externallyPowered: Boolean) {
    fun isCritical(threshold: Int): Boolean = !externallyPowered && level <= threshold

    companion object {
        internal fun fromReading(
            level: Int,
            scale: Int,
            plugged: Int,
            chargingStatus: Boolean,
            fallback: BatteryPowerState
        ): BatteryPowerState {
            val percent = if (level >= 0 && scale > 0 && level <= scale) {
                (level.toLong() * 100 / scale).toInt()
            } else {
                fallback.level
            }
            val powered = if (plugged >= 0) plugged != 0 else chargingStatus
            return BatteryPowerState(percent, powered)
        }
    }
}

/** First observation initializes state; only a change in the pause decision emits an event. */
internal class BatteryCriticalTransitions(private val threshold: Int) {
    private var previous: Boolean? = null

    fun observe(power: BatteryPowerState): Boolean? {
        val critical = power.isCritical(threshold)
        val old = previous
        previous = critical
        return if (old != null && old != critical) critical else null
    }
}
