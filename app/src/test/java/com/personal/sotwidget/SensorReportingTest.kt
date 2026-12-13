package com.personal.sotwidget
import org.junit.Assert.*
import org.junit.Test
class SensorReportingTest {
    @Test fun unknownPowerIsNotLowPower() {
        assertEquals("power not reported",ChargeTracker.powerBand(0f))
        assertEquals("power not reported",ChargeTracker.powerBand(Float.NaN))
        assertEquals("low-power",ChargeTracker.powerBand(2f))
        assertEquals("30–49W",ChargeTracker.powerBand(36f))
        assertEquals("AC · power not reported",ChargeTracker.profileLabel("AC · low-power",0f))
        assertEquals("USB · low-power",ChargeTracker.profileLabel("USB · low-power",2f))
    }
}
