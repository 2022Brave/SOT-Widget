package com.personal.sotwidget

import android.os.PowerManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class ChargingFramePolicyTest {
    @Test fun balancedAndDisplayModesHaveBoundedCadence() {
        val normal=PowerManager.THERMAL_STATUS_NONE
        assertEquals(60,ChargingFramePolicy.targetHz(true,ChargingFramePolicy.Mode.BALANCED,120f,normal,false,true))
        assertEquals(120,ChargingFramePolicy.targetHz(true,ChargingFramePolicy.Mode.DISPLAY,120f,normal,false,true))
        assertEquals(30,ChargingFramePolicy.targetHz(false,ChargingFramePolicy.Mode.DISPLAY,144f,normal,false,true))
        assertEquals(30,ChargingFramePolicy.targetHz(true,ChargingFramePolicy.Mode.EFFICIENT,120f,normal,false,true))
        assertEquals(60,ChargingFramePolicy.targetHz(true,ChargingFramePolicy.Mode.DISPLAY,Float.NaN,normal,false,true))
    }
    @Test fun thermalBatterySaverAndReducedMotionOverrideFrameBudget() {
        val mode=ChargingFramePolicy.Mode.DISPLAY
        assertEquals(24,ChargingFramePolicy.targetHz(true,mode,120f,PowerManager.THERMAL_STATUS_MODERATE,false,true))
        assertEquals(0,ChargingFramePolicy.targetHz(true,mode,120f,PowerManager.THERMAL_STATUS_SEVERE,false,true))
        assertEquals(0,ChargingFramePolicy.targetHz(true,mode,120f,0,true,true))
        assertEquals(0,ChargingFramePolicy.targetHz(true,mode,120f,0,false,false))
        assertEquals(34L,ChargingFramePolicy.intervalMs(30))
    }
    @Test fun balancedDefaultAndPersistedPreference() {
        val app=RuntimeEnvironment.getApplication()
        assertEquals(ChargingFramePolicy.Mode.BALANCED,ChargingFramePolicy.mode(app))
        ChargingFramePolicy.setMode(app,ChargingFramePolicy.Mode.DISPLAY)
        assertEquals(ChargingFramePolicy.Mode.DISPLAY,ChargingFramePolicy.mode(app))
    }
}
