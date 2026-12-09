package com.personal.sotwidget

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class MotionTelemetryTest {
    @Test fun invalidVoltageCannotProducePower() {
        val b = BatterySnapshot(64, 1, BatteryManager.BATTERY_STATUS_CHARGING, 0, 1000, 32f, 2, -1, -1, "AC")
        assertFalse(b.hasVoltage)
        assertFalse(b.hasPower)
        assertEquals(0f, b.powerW, 0f)
    }
    @Test fun validPowerUsesDocumentedUnits() {
        val b = BatterySnapshot(64, 1, BatteryManager.BATTERY_STATUS_CHARGING, 4000, 2000000, 32f, 2, -1, -1, "AC")
        assertTrue(b.hasPower)
        assertEquals(8f, b.powerW, .01f)
        assertEquals(2000f, b.currentMa, .01f)
    }
    @Test fun reducedMotionResetsTransform() {
        val app = RuntimeEnvironment.getApplication()
        MotionPolicy.setPrefersMotion(app, false)
        val v = android.view.View(app)
        v.alpha = .3f; v.translationY = 20f
        MotionPolicy.enter(v, 12f)
        assertFalse(MotionPolicy.enabled(app))
        assertEquals(1f, v.alpha, 0f)
        assertEquals(0f, v.translationY, 0f)
    }
}
