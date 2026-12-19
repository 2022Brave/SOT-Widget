package com.personal.sotwidget

import android.os.PowerManager
import org.junit.Assert.*
import org.junit.Test

class ChargingMotionChoreographyTest {
    @Test fun stylesHaveIndividualBoundedRhythm() {
        assertEquals(6,ChargingStyle.values().map { ChargingMotion.periodMs(it) }.distinct().size)
        ChargingStyle.values().forEach { style ->
            assertEquals(0f,ChargingMotion.phase(style,-1),.001f)
            assertEquals(.5f,ChargingMotion.phase(style,ChargingMotion.periodMs(style)/2),.001f)
            assertEquals(0f,ChargingMotion.phase(style,ChargingMotion.periodMs(style)),.001f)
        }
    }
    @Test fun decorativeIntensityDependsOnlyOnStateAndMotionPolicy() {
        assertEquals(.65f,ChargingMotion.intensity(ChargingState.CHARGING,1f,true),.001f)
        assertEquals(0f,ChargingMotion.intensity(ChargingState.CHARGING,1f,false),.001f)
        assertEquals(0f,ChargingMotion.intensity(ChargingState.FULL,1f,true),.001f)
        assertEquals(0f,ChargingMotion.intensity(ChargingState.CONNECTED,1f,true),.001f)
        assertEquals(.5f,ChargingMotion.completion(450L)!!,.001f)
        assertNull(ChargingMotion.completion(900L))
    }
    @Test fun sliderDeformsInGestureDirectionWithoutChangingProgress() {
        val slow=ElasticDrag.shape(8f,100,2f,0f)
        val fast=ElasticDrag.shape(100f,16,2f,0f)
        val reverse=ElasticDrag.shape(-100f,16,2f,0f)
        assertTrue(fast.stretch>slow.stretch)
        assertTrue(fast.bias>0f)
        assertTrue(reverse.bias<0f)
        assertEquals(fast.stretch,reverse.stretch,.001f)
        assertEquals(0f,ElasticDrag.shape(0f,16,2f,0f).bias,.001f)
    }
    @Test fun maxRefreshRequestRespectsPowerAndThermalPolicy() {
        assertTrue(DisplayRefreshPolicy.mayRequestMaximum(false,PowerManager.THERMAL_STATUS_NONE,true))
        assertFalse(DisplayRefreshPolicy.mayRequestMaximum(true,PowerManager.THERMAL_STATUS_NONE,true))
        assertFalse(DisplayRefreshPolicy.mayRequestMaximum(false,PowerManager.THERMAL_STATUS_MODERATE,true))
        assertFalse(DisplayRefreshPolicy.mayRequestMaximum(false,PowerManager.THERMAL_STATUS_NONE,false))
        assertEquals(165,ChargingFramePolicy.targetHz(true,ChargingFramePolicy.Mode.DISPLAY,165f,PowerManager.THERMAL_STATUS_NONE,false,true))
    }
}
