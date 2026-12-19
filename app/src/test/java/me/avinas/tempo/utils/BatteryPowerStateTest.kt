package me.avinas.tempo.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryPowerStateTest {
    @Test
    fun criticalThresholdIsInclusiveOnlyWhileUnplugged() {
        for (level in 0..100) {
            assertEquals(level <= 20, BatteryPowerState(level, false).isCritical(20))
            assertFalse(BatteryPowerState(level, true).isCritical(20))
        }
    }

    @Test
    fun customDesktopThresholdChangesDecisionWithoutChangingTrackingDefault() {
        val at25 = BatteryPowerState(25, false)
        assertTrue(at25.isCritical(30))
        assertFalse(at25.isCritical(20))
        val at15 = BatteryPowerState(15, false)
        assertFalse(at15.isCritical(10))
        assertTrue(at15.isCritical(20))
    }

    @Test
    fun everySupportedDesktopThresholdIsInclusiveAndExternalPowerOverridesIt() {
        for (threshold in 5..50) {
            assertTrue(BatteryPowerState(threshold, false).isCritical(threshold))
            assertFalse(BatteryPowerState(threshold + 1, false).isCritical(threshold))
            assertFalse(BatteryPowerState(threshold, true).isCritical(threshold))
        }
    }

    @Test
    fun pluggedStateIncludesAdaptiveChargingAndUnplugOverridesStaleStatus() {
        val fallback = BatteryPowerState(100, false)
        assertEquals(
            BatteryPowerState(12, true),
            BatteryPowerState.fromReading(12, 100, 1, false, fallback)
        )
        assertEquals(
            BatteryPowerState(12, false),
            BatteryPowerState.fromReading(12, 100, 0, true, fallback)
        )
        assertEquals(
            BatteryPowerState(12, true),
            BatteryPowerState.fromReading(6, 50, -1, true, fallback)
        )
        assertEquals(
            100,
            BatteryPowerState.fromReading(Int.MIN_VALUE, 100, 0, false, fallback).level
        )
    }

    @Test
    fun transitionSequenceResumesOnPlugAndPausesOnUnplugWithoutRepeatedDispatch() {
        val tracker = BatteryCriticalTransitions(20)
        assertNull(tracker.observe(BatteryPowerState(20, false)))
        assertNull(tracker.observe(BatteryPowerState(19, false)))
        assertEquals(false, tracker.observe(BatteryPowerState(19, true)))
        assertNull(tracker.observe(BatteryPowerState(20, true)))
        assertEquals(true, tracker.observe(BatteryPowerState(20, false)))
        assertEquals(false, tracker.observe(BatteryPowerState(21, false)))
        assertNull(tracker.observe(BatteryPowerState(22, false)))
        assertEquals(true, tracker.observe(BatteryPowerState(20, false)))
    }
}
