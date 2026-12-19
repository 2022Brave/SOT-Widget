package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class WidgetSizingTest {
    @Test fun smallWidgetsPrioritizeTimer() {
        val small = WidgetSizing.compact(110, 48, 1f, true, true)
        assertFalse(small.goal)
        assertFalse(small.battery)
        val wide = WidgetSizing.compact(320, 60, 1f, true, true)
        assertTrue(wide.goal)
        assertTrue(wide.battery)
        assertTrue(wide.timerSp >= small.timerSp)
    }
    @Test fun constrainedWidthPrioritizesBatteryOverDecorativeGoal() {
        val constrained=WidgetSizing.compact(205,60,1f,true,true)
        assertFalse(constrained.goal)
        assertTrue(constrained.battery)
    }
    @Test fun largeFontScaleReducesOptionalContent() {
        val normal = WidgetSizing.compact(240, 60, 1f, true, true)
        val large = WidgetSizing.compact(240, 60, 2f, true, true)
        assertTrue(normal.goal)
        assertFalse(large.battery)
        assertTrue(WidgetSizing.timerSp(160, 2f, 30f) <= WidgetSizing.timerSp(160, 1f, 30f))
    }
    @Test fun missingChargeFallbackExplicitlyIdentifiesToday() {
        assertTrue(WidgetSizing.periodLabel(WidgetPreferences.SINCE_FULL_CHARGE, true, true).startsWith("TODAY"))
    }
}
