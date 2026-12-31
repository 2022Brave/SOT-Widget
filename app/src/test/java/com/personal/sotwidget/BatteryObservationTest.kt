package com.personal.sotwidget

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test

class BatteryObservationTest {
    private val charging = BatteryManager.BATTERY_STATUS_CHARGING
    private val discharging = BatteryManager.BATTERY_STATUS_DISCHARGING
    private val unknown = BatteryManager.BATTERY_STATUS_UNKNOWN

    @Test fun onlyValidRawBatteryLevelIsNormalized() {
        assertEquals(17, BatteryObservation.from(17,100,1,charging).level)
        assertEquals(50, BatteryObservation.from(Int.MAX_VALUE/2+1,Int.MAX_VALUE,1,charging).level)
        assertEquals(100, BatteryObservation.from(Int.MAX_VALUE,Int.MAX_VALUE,1,charging).level)
        for ((level,scale) in listOf(-1 to 100, 101 to 100, 20 to 0, 20 to -1))
            assertEquals(-1, BatteryObservation.from(level,scale,1,charging).level)
        assertEquals(-1, BatteryObservation.from(17,100,1,charging,false).level)
    }

    @Test fun missingAndContradictoryConnectionCannotEndOrStartSession() {
        for (plug in listOf(Int.MIN_VALUE,-1,0)) {
            val state = BatteryObservation.from(20,100,plug,charging)
            assertFalse(state.available)
            assertEquals("Unavailable",state.source)
        }
        assertFalse(BatteryObservation.from(17,100,1,charging,false).available)
        assertTrue(BatteryObservation.from(20,100,0,discharging).available)
        assertTrue(BatteryObservation.from(100,100,0,BatteryManager.BATTERY_STATUS_FULL).available)
    }

    @Test fun documentedSourcesRemainDistinctAndUnknownStatusIsNotIdle() {
        val sources = mapOf(0 to "On battery",1 to "AC",2 to "USB",4 to "Wireless",8 to "Dock",3 to "Other source",16 to "Other source")
        for ((flag,label) in sources) {
            val state = BatteryObservation.from(20,100,flag,999)
            assertTrue(state.available)
            assertEquals(label,state.source)
            assertEquals(unknown,state.status)
        }
        val b = BatterySnapshot(20,1,unknown,4000,2000000,20.8f,2,-1,1269000,"AC")
        val reading = ChargingReading.from(b)
        assertEquals(ChargingState.CONNECTED,reading.state)
        assertEquals("Connected · status unknown",reading.stateText)
        assertNull(reading.watts)
        val events = ChargingEvents()
        events.reset(b.copy(status=charging))
        assertNull(events.update(b))
        assertNull(events.update(b.copy(status=charging)))
    }
}
