package com.personal.sotwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.BatteryManager
import android.appwidget.AppWidgetHostView
import android.view.View
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class ChargingExperienceTest {
    private fun battery(plugged:Int=1,status:Int=BatteryManager.BATTERY_STATUS_CHARGING,level:Int=64,voltage:Int=4000,current:Int=2000000) =
        BatterySnapshot(level,plugged,status,voltage,current,32f,2,-1,-1,"AC")

    @Test fun onlyRealChargingWithValidSensorsShowsWatts() {
        assertEquals(8f, ChargingReading.from(battery()).watts!!, .01f)
        val missing=ChargingReading.from(battery(voltage=0))
        assertNull(missing.watts)
        assertEquals("Power not reported",missing.powerText)
        assertEquals(ChargingState.UNPLUGGED,ChargingReading.from(battery(plugged=0)).state)
        assertNull(ChargingReading.from(battery(plugged=0)).watts)
        val full=ChargingReading.from(battery(status=BatteryManager.BATTERY_STATUS_FULL,level=100))
        assertEquals("Fully charged",full.powerText)
        assertNull(full.watts)
    }
    @Test fun chargingSoundsDoNotRepeatOnStickyOrUnchangedReadings() {
        val e=ChargingEvents()
        val disconnected=battery(plugged=0)
        val connected=battery(status=BatteryManager.BATTERY_STATUS_NOT_CHARGING)
        val charging=battery()
        val full=battery(status=BatteryManager.BATTERY_STATUS_FULL,level=100)
        e.reset(disconnected)
        assertNull(e.update(disconnected))
        assertEquals(ChargingEvent.CONNECTED,e.update(connected))
        assertNull(e.update(connected))
        assertEquals(ChargingEvent.STARTED,e.update(charging))
        assertNull(e.update(charging))
        assertEquals(ChargingEvent.FULL,e.update(full))
        assertNull(e.update(full))
        e.reset(charging)
        assertNull(e.update(charging))
    }
    @Test fun preferencesDefaultToWidgetPulseAndSilent() {
        val app=RuntimeEnvironment.getApplication()
        assertEquals(ChargingStyle.WIDGET_PULSE,ChargingExperience.style(app))
        assertFalse(ChargingExperience.soundEnabled(app))
        ChargingExperience.setStyle(app,ChargingStyle.LIQUID_ENERGY)
        ChargingExperience.setSoundEnabled(app,true)
        assertEquals(ChargingStyle.LIQUID_ENERGY,ChargingExperience.style(app))
        assertTrue(ChargingExperience.soundEnabled(app))
    }
    @Test fun everyStyleRendersForActualAndUnavailableReadings() {
        val app=RuntimeEnvironment.getApplication()
        val colors=SotTheme.colors(WidgetPreferences.AMOLED)
        val accent=SotTheme.accent(WidgetPreferences.ACCENT_CYAN)
        val renderer=ChargeArtwork(colors,accent)
        val canvas=Canvas(Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888))
        for(style in ChargingStyle.values()) {
            for(b in listOf(battery(),battery(voltage=0,level=-1),battery(plugged=0),battery(status=BatteryManager.BATTERY_STATUS_FULL,level=100))) {
                renderer.draw(canvas,240f,240f,style,ChargingReading.from(b),.25f,.5f)
            }
        }
        val widget=TelemetryWidget.render(app,190,TelemetryWidget.Kind.CHARGING,true,battery(),emptyList(),emptyList(),300,380)
            .apply(app,AppWidgetHostView(app))
        assertEquals(View.VISIBLE,widget.findViewById<ImageView>(R.id.telemetry_chart).visibility)
    }
}
