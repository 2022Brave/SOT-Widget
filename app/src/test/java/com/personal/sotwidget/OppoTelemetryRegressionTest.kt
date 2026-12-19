package com.personal.sotwidget

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test

class OppoTelemetryRegressionTest {
    private fun battery(voltage: Int = 3, current: Int = 0, plugged: Int = 1,
                        status: Int = BatteryManager.BATTERY_STATUS_CHARGING, level: Int = 17) =
        BatterySnapshot(level, plugged, status, voltage, current, 20.8f, 2, 22, 1269000, "AC")

    @Test fun recordingRemainsChargingWithoutInventingPower() {
        for (current in listOf(0, 4000, 11000, Int.MIN_VALUE)) {
            val b = battery(current = current)
            val reading = ChargingReading.from(b)
            assertEquals(ChargingState.CHARGING, reading.state)
            assertEquals("17%", reading.levelText)
            assertFalse(b.hasVoltage)
            assertNull(reading.watts)
            assertEquals("Power not reported", reading.powerText)
        }
    }

    @Test fun positiveCurrentOnlyQualifiesForChargingPeak() {
        assertEquals(8f, battery(voltage = 4000, current = 2000000).chargingPowerW!!, .01f)
        for (current in listOf(0, -2000000, Int.MIN_VALUE)) {
            assertNull(battery(voltage = 4000, current = current).chargingPowerW)
        }
        assertEquals(-2000f, battery(current = -2000000).signedCurrentMa!!, .01f)
        assertNull(battery(voltage = 4000, current = 2000000, plugged = 0).chargingPowerW)
    }

    @Test fun pluggedPausesAreNotCompletedSessions() {
        val charging = battery()
        val paused = battery(status = BatteryManager.BATTERY_STATUS_NOT_CHARGING)
        val unknown = battery(status = BatteryManager.BATTERY_STATUS_UNKNOWN)
        assertTrue(ChargeTracker.isActivelyCharging(charging))
        assertFalse(ChargeTracker.isActivelyCharging(paused))
        assertFalse(ChargeTracker.isActivelyCharging(unknown))
        assertFalse(ChargeTracker.endsSession(paused))
        assertFalse(ChargeTracker.endsSession(unknown))
        assertTrue(ChargeTracker.endsSession(battery(plugged = 0)))
        assertTrue(ChargeTracker.endsSession(battery(status = BatteryManager.BATTERY_STATUS_FULL, level = 100)))
    }
    @Test fun missingObservationNeverClaimsOnBatteryOrPlaysInitialConnectionSound() {
        val unknown = battery(plugged = 0).copy(observationAvailable = false)
        val reading = ChargingReading.from(unknown)
        assertFalse(reading.observationAvailable)
        assertEquals("Charge state unavailable", reading.stateText)
        assertEquals("Charge state unavailable", reading.powerText)
        assertNull(reading.watts)
        val events = ChargingEvents()
        events.reset(unknown)
        assertNull(events.update(battery()))
        assertNull(events.update(unknown))
        assertNull(events.update(battery()))
    }
}
