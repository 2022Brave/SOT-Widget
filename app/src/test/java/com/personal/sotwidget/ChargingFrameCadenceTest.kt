package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class ChargingFrameCadenceTest {
    private fun count(displayHz:Int,targetHz:Int,seconds:Int):Int {
        val cadence=ChargingFrameCadence()
        return (0 until displayHz*seconds).count { frame ->
            cadence.shouldDraw(frame*1_000_000_000L/displayHz,targetHz)
        }
    }

    @Test fun integerDivisorsOfHighRefreshKeepRequestedCadence() {
        assertEquals(120,count(120,60,2))
        assertEquals(60,count(120,30,2))
        assertEquals(240,count(120,120,2))
    }
    @Test fun nonIntegerDivisorUsesFractionalDeadline() {
        assertEquals(120,count(90,60,2))
        assertEquals(48,count(120,24,2))
    }
    @Test fun noBurstAfterStall() {
        val cadence=ChargingFrameCadence()
        assertTrue(cadence.shouldDraw(0L,30))
        assertTrue(cadence.shouldDraw(2_000_000_000L,30))
        assertFalse(cadence.shouldDraw(2_008_333_333L,30))
        assertTrue(cadence.shouldDraw(2_033_333_333L,30))
    }
    @Test fun disabledAndRateChangesResetBudget() {
        val cadence=ChargingFrameCadence()
        assertTrue(cadence.shouldDraw(0L,30))
        assertFalse(cadence.shouldDraw(8_333_333L,30))
        assertTrue(cadence.shouldDraw(8_333_333L,120))
        assertFalse(cadence.shouldDraw(10_000_000L,0))
        assertTrue(cadence.shouldDraw(12_000_000L,60))
        cadence.reset()
        assertTrue(cadence.shouldDraw(12_000_000L,60))
    }
}
