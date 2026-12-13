package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class CinematicWidgetTest {
    @Test fun onlyPremiumStylesUseGpuRenderer() {
        assertEquals(1,CinematicChargingArtwork.mode(ChargingStyle.CRYSTAL_CHARGE))
        assertEquals(2,CinematicChargingArtwork.mode(ChargingStyle.PRISM_FLOW))
        assertEquals(3,CinematicChargingArtwork.mode(ChargingStyle.LIQUID_CORE))
        assertEquals(0,CinematicChargingArtwork.mode(ChargingStyle.WIDGET_PULSE))
        assertFalse(CinematicChargingArtwork.supported(31,true,true,1))
        assertFalse(CinematicChargingArtwork.supported(35,false,true,2))
        assertFalse(CinematicChargingArtwork.supported(35,true,false,3))
        assertTrue(CinematicChargingArtwork.supported(35,true,true,1))
    }
    @Test fun dashboardPreferencesAreIndependentAndClearable() {
        val app=RuntimeEnvironment.getApplication()
        WidgetPreferences.setDashboardFocus(app,101,WidgetPreferences.DASHBOARD_TRENDS)
        WidgetPreferences.setDashboardFocus(app,102,WidgetPreferences.DASHBOARD_APPS)
        assertEquals(WidgetPreferences.DASHBOARD_TRENDS,WidgetPreferences.dashboardFocus(app,101))
        assertEquals(WidgetPreferences.DASHBOARD_APPS,WidgetPreferences.dashboardFocus(app,102))
        WidgetPreferences.clearWidget(app,101)
        assertEquals(WidgetPreferences.DASHBOARD_BALANCED,WidgetPreferences.dashboardFocus(app,101))
    }
}
