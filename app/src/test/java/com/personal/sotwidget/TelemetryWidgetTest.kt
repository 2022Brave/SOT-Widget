package com.personal.sotwidget
import android.appwidget.AppWidgetHostView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class TelemetryWidgetTest {
    @Test fun glassFinishesArePerWidgetAndRespectTheme() {
        val app = RuntimeEnvironment.getApplication()
        WidgetPreferences.setGlassFinish(app,601,WidgetPreferences.GLASS_CLEAR)
        assertEquals(WidgetPreferences.GLASS_CLEAR,WidgetPreferences.glassFinish(app,601))
        assertEquals(WidgetPreferences.GLASS_STANDARD,WidgetPreferences.glassFinish(app,602))
        assertEquals(R.drawable.bg_widget_clear_glass_pill,SotTheme.widgetBackground(WidgetPreferences.LIQUID_GLASS,WidgetPreferences.CORNER_PILL,WidgetPreferences.GLASS_CLEAR))
        assertEquals(R.drawable.bg_widget_smoked_glass_rounded,SotTheme.widgetBackground(WidgetPreferences.LIQUID_GLASS,WidgetPreferences.CORNER_ROUNDED,WidgetPreferences.GLASS_SMOKED))
        assertEquals(SotTheme.widgetBackground(WidgetPreferences.AMOLED,WidgetPreferences.CORNER_PILL),
            SotTheme.widgetBackground(WidgetPreferences.AMOLED,WidgetPreferences.CORNER_PILL,WidgetPreferences.GLASS_CLEAR))
        WidgetPreferences.clearWidget(app,601)
        assertEquals(WidgetPreferences.GLASS_STANDARD,WidgetPreferences.glassFinish(app,601))
    }
    @Test fun widgetStyleOverridesAreIndependentAndClearable() {
        val app = RuntimeEnvironment.getApplication()
        ChargingExperience.setStyle(app, ChargingStyle.WIDGET_PULSE)
        WidgetPreferences.setChargingStyle(app, 501, ChargingStyle.LIQUID_ENERGY)
        WidgetPreferences.setShowChargingArtwork(app, 501, false)
        assertEquals(ChargingStyle.LIQUID_ENERGY, WidgetPreferences.chargingStyle(app, 501))
        assertEquals(ChargingStyle.WIDGET_PULSE, WidgetPreferences.chargingStyle(app, 502))
        assertFalse(WidgetPreferences.showChargingArtwork(app, 501))
        assertTrue(WidgetPreferences.showChargingArtwork(app, 502))
        WidgetPreferences.clearWidget(app, 501)
        assertNull(WidgetPreferences.chargingStyleOverride(app, 501))
        assertTrue(WidgetPreferences.showChargingArtwork(app, 501))
    }
    @Test fun artworkRespectsSizeFontScaleAndPreference() {
        assertTrue(TelemetryWidget.shouldShowArtwork(240,340,1f,true))
        assertFalse(TelemetryWidget.shouldShowArtwork(240,340,1.5f,true))
        assertFalse(TelemetryWidget.shouldShowArtwork(240,440,1f,false))
        assertFalse(TelemetryWidget.shouldShowArtwork(180,440,1f,true))
    }
    @Test fun fullBatteryDoesNotAskToConnectPower() {
        val app = RuntimeEnvironment.getApplication()
        val b = BatterySnapshot(100,1,android.os.BatteryManager.BATTERY_STATUS_FULL,4000,0,32f,2,-1,-1,"AC")
        val v = TelemetryWidget.render(app,503,TelemetryWidget.Kind.CHARGING,false,b,emptyList(),emptyList())
            .apply(app,AppWidgetHostView(app))
        assertEquals("Charging complete",v.findViewById<TextView>(R.id.telemetry_secondary).text.toString())
    }
    @Test fun missingSensorsAreNotPresentedAsZeroPower() {
        val app = RuntimeEnvironment.getApplication()
        val snapshot = BatterySnapshot(64, 1, android.os.BatteryManager.BATTERY_STATUS_CHARGING, 3800, -1, 32f, 2, -1, -1, "AC")
        for (large in listOf(false, true)) {
            val v = TelemetryWidget.render(app, 123, TelemetryWidget.Kind.CHARGING, large, snapshot, emptyList(), emptyList()).apply(app, AppWidgetHostView(app))
            assertEquals("—", v.findViewById<TextView>(R.id.telemetry_value).text.toString())
        }
    }
    @Test fun batteryLevelAndExpandedLayoutUseRecordedValues() {
        val app = RuntimeEnvironment.getApplication()
        val snapshot = BatterySnapshot(64, 0, 0, 3800, -1, 32f, 2, -1, -1, "On battery")
        assertFalse(TelemetryWidget.expanded(240, 150))
        assertTrue(TelemetryWidget.expanded(240, 240))
        val v = TelemetryWidget.render(app, 124, TelemetryWidget.Kind.BATTERY, true, snapshot, emptyList(), emptyList()).apply(app, AppWidgetHostView(app))
        assertEquals("64%", v.findViewById<TextView>(R.id.telemetry_value).text.toString())
        assertEquals("Not enough recorded samples", v.findViewById<TextView>(R.id.telemetry_history).text.toString())
    }
}
