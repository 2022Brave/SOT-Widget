package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class ObservedChargeProgressTest {
    @Test fun chargeCounterUsesDocumentedUnitsWithoutInventingWatts() {
        assertEquals(49.0, ObservedChargeProgress.counterGainMah(1269000, 1318000)!!, .001)
        assertEquals(-49.0, ObservedChargeProgress.counterGainMah(1318000, 1269000)!!, .001)
        assertEquals(0.0, ObservedChargeProgress.counterGainMah(1269000, 1269000)!!, .001)
        assertNull(ObservedChargeProgress.counterGainMah(-1, 1318000))
        assertNull(ObservedChargeProgress.counterGainMah(1269000, Int.MIN_VALUE))
        assertNull(ObservedChargeProgress.counterGainMah(null, 1318000))
    }
    @Test fun observationsNeedTimeAndLevelResolution() {
        assertNull(ObservedChargeProgress.rate(17, 20, 82_000))
        assertNull(ObservedChargeProgress.rate(17, 18, 300_000))
        assertNull(ObservedChargeProgress.rate(-1, 20, 300_000))
        assertNull(ObservedChargeProgress.rate(20, 17, 300_000))
        assertEquals(36.0, ObservedChargeProgress.rate(17, 20, 300_000)!!, .001)
    }
    @Test fun sourceChangesNeverAttributeMixedSessionsToOneCharger() {
        assertEquals("AC", ObservedChargeProgress.mergeSource("AC", "AC"))
        assertEquals("Mixed sources", ObservedChargeProgress.mergeSource("AC", "USB"))
        assertEquals("Mixed sources", ObservedChargeProgress.mergeSource("Mixed sources", "AC"))
    }
    @Test fun missingStickyBatteryObservationDoesNotEndSession() {
        val b = BatterySnapshot(-1, 0, 1, 0, -1, -273.15f, 1, -1, -1, "On battery", false)
        assertFalse(ChargeTracker.endsSession(b))
        assertFalse(ChargeTracker.isActivelyCharging(b))
    }
}
