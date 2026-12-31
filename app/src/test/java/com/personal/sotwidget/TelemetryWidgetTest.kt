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
        val cases = listOf(snapshot, snapshot.copy(voltageMv = 3, currentUa = 4000),
            snapshot.copy(currentUa = 0), snapshot.copy(currentUa = -2000000),
            snapshot.copy(currentUa = Int.MIN_VALUE))
        for (large in listOf(false, true)) {
            for (reading in cases) {
                val v = TelemetryWidget.render(app, 123, TelemetryWidget.Kind.CHARGING, large, reading, emptyList(), emptyList()).apply(app, AppWidgetHostView(app))
                // The primary number is the factual battery percentage, never a power placeholder.
                assertEquals("64%", v.findViewById<TextView>(R.id.telemetry_value).text.toString())
                assertEquals("Charging · AC", v.findViewById<TextView>(R.id.telemetry_status).text.toString())
                assertEquals("Power not reported", v.findViewById<TextView>(R.id.telemetry_secondary).text.toString())
            }
            val valid = TelemetryWidget.render(app, 123, TelemetryWidget.Kind.CHARGING, large,
                snapshot.copy(voltageMv = 4000, currentUa = 2000000), emptyList(), emptyList()).apply(app, AppWidgetHostView(app))
            assertEquals("≈8.0 W", valid.findViewById<TextView>(R.id.telemetry_value).text.toString())
            assertEquals("64% · Battery-side est.", valid.findViewById<TextView>(R.id.telemetry_secondary).text.toString())
        }
    }
    @Test fun historyFiltersArePerWidgetAndRenderSelectedPeriod() {
        val app=RuntimeEnvironment.getApplication()
        WidgetPreferences.setTelemetryPeriod(app,701,7)
        assertEquals(7,WidgetPreferences.telemetryPeriod(app,701))
        assertEquals(1,WidgetPreferences.telemetryPeriod(app,702))
        val b=BatterySnapshot(64,0,0,3800,-1,32f,2,-1,-1,"On battery")
        val v=TelemetryWidget.render(app,701,TelemetryWidget.Kind.BATTERY,true,b,emptyList(),emptyList()).apply(app,AppWidgetHostView(app))
        assertEquals("BATTERY · 7D ▾",v.findViewById<TextView>(R.id.telemetry_history_title).text.toString())
        assertFalse(TelemetryWidget.expanded(240,240,1.4f))
        assertEquals(DashboardWidget.Tier.SMALL,DashboardWidget.tier(250,290,1.5f))
        WidgetPreferences.clearWidget(app,701)
        assertEquals(1,WidgetPreferences.telemetryPeriod(app,701))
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
    @Test fun unknownConnectionDoesNotClaimUnplugged() {
        val app = RuntimeEnvironment.getApplication()
        val unknown = BatterySnapshot(64, 0, 0, 3800, -1, 32f, 2, -1, -1, "On battery", false)
        for (large in listOf(false, true)) {
            val views = TelemetryWidget.render(app, 504, TelemetryWidget.Kind.CHARGING, large, unknown,
                emptyList(), emptyList()).apply(app, AppWidgetHostView(app))
            assertEquals("64%", views.findViewById<TextView>(R.id.telemetry_value).text.toString())
            assertEquals("Charge state unavailable", views.findViewById<TextView>(R.id.telemetry_status).text.toString())
            assertEquals("Awaiting battery observation", views.findViewById<TextView>(R.id.telemetry_secondary).text.toString())
        }
    }
    @Test fun knownConnectionWithUnknownStatusIsNotIdleOrCharging() {
        val app = RuntimeEnvironment.getApplication()
        val b = BatterySnapshot(64,1,android.os.BatteryManager.BATTERY_STATUS_UNKNOWN,4000,2000000,32f,2,-1,-1,"AC")
        for (large in listOf(false,true)) {
            val v = TelemetryWidget.render(app,506,TelemetryWidget.Kind.CHARGING,large,b,emptyList(),emptyList())
                .apply(app,AppWidgetHostView(app))
            assertEquals("64%", v.findViewById<TextView>(R.id.telemetry_value).text.toString())
            assertEquals("Connected · status unknown", v.findViewById<TextView>(R.id.telemetry_status).text.toString())
            assertEquals("Awaiting charge status", v.findViewById<TextView>(R.id.telemetry_secondary).text.toString())
        }
    }
    @Test fun oldLevelHistoryRemainsVisibleAsUnlinkedPoints() {
        val app = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val battery = BatterySnapshot(64,0,android.os.BatteryManager.BATTERY_STATUS_DISCHARGING,3800,0,32f,2,-1,-1,"On battery")
        val history = listOf(BatteryHistorySample(now-600_000,65,32f,3.8f,0f,0f,false,"On battery"),
            BatteryHistorySample(now-300_000,64,32f,3.8f,0f,0f,false,"On battery"))
        assertTrue(BatteryHistoryIntervals.pairs(history).isEmpty())
        val views=TelemetryWidget.render(app,705,TelemetryWidget.Kind.BATTERY,true,battery,history,emptyList())
            .apply(app,AppWidgetHostView(app))
        assertEquals(android.view.View.VISIBLE,views.findViewById<android.view.View>(R.id.telemetry_chart).visibility)
        assertEquals("Recorded range  64–65%",views.findViewById<TextView>(R.id.telemetry_history).text.toString())
    }

}
