package com.personal.sotwidget

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test

class ChargeObservationWindowTest {
    private val charging = BatterySnapshot(17, 1, BatteryManager.BATTERY_STATUS_CHARGING,
        3, 0, 20.8f, 2, 22, 1269000, "AC")

    @Test fun elapsedDeadlineIsBoundedAndDuplicateStartsDoNotExtendIt() {
        val w = ChargeObservationWindow()
        assertFalse(w.isActive(1000L))
        val deadline = w.begin(1000L)
        assertEquals(1000L + ChargeObservationWindow.DURATION_MS, deadline)
        assertEquals(deadline, w.begin(2000L))
        assertTrue(w.isActive(deadline - 1L))
        assertEquals(1L, w.remainingMs(deadline - 1L))
        assertFalse(w.isActive(deadline))
        assertEquals(0L, w.remainingMs(deadline + 60_000L))
        assertEquals(deadline + ChargeObservationWindow.DURATION_MS, w.begin(deadline))
        assertTrue(w.isActive(deadline + 1L))
    }

    @Test fun staticPresentationUpdatesOnlyForObservedLevelOrConnectionChanges() {
        val w = ChargeObservationWindow()
        w.begin(1000L)
        assertTrue(w.shouldPresent(charging))
        assertFalse(w.shouldPresent(charging.copy(currentUa = 9000, chargeCounterUah = 1270000)))
        assertTrue(w.shouldPresent(charging.copy(level = 18)))
        assertTrue(w.shouldPresent(charging.copy(level = 18, plugged = 2, source = "USB")))
        assertTrue(w.shouldPresent(charging.copy(level = 18, plugged = 2, status = BatteryManager.BATTERY_STATUS_NOT_CHARGING)))
        val unknown = charging.copy(level = 18, observationAvailable = false)
        assertTrue(w.shouldPresent(unknown))
        assertFalse(w.shouldPresent(unknown.copy(plugged = 0, status = BatteryManager.BATTERY_STATUS_UNKNOWN)))
        assertTrue(w.shouldPresent(charging.copy(level = 18, plugged = 0, status = BatteryManager.BATTERY_STATUS_DISCHARGING)))
        assertFalse(w.shouldPresent(charging.copy(level = 18, plugged = 0, status = BatteryManager.BATTERY_STATUS_DISCHARGING)))
    }
}
