package com.personal.sotwidget
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class ReleaseReadinessTest {
    @Test fun expandedTrendChartReservesRoomForMetricsAndFontScale() {
        assertEquals(70,DashboardWidget.trendHeight(290,1f))
        assertEquals(100,DashboardWidget.trendHeight(400,1f))
        assertEquals(0,DashboardWidget.trendHeight(290,1.5f))
        assertEquals(70,DashboardWidget.trendHeight(400,1.5f))
    }
    @Test fun legacyWidgetAndStyleIdentifiersStayStable() {
        assertEquals(0,ChargingStyle.WIDGET_PULSE.ordinal)
        assertEquals(1,ChargingStyle.SUPERCAR_HMI.ordinal)
        assertEquals(2,ChargingStyle.LIQUID_ENERGY.ordinal)
        assertEquals(3,ChargingStyle.CRYSTAL_CHARGE.ordinal)
        assertEquals(4,ChargingStyle.PRISM_FLOW.ordinal)
        assertEquals(5,ChargingStyle.LIQUID_CORE.ordinal)
        assertEquals(0,WidgetPreferences.GLASS_STANDARD)
        assertEquals(1,WidgetPreferences.GLASS_CLEAR)
        assertEquals(2,WidgetPreferences.GLASS_SMOKED)
    }
}
