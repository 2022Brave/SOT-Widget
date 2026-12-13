package com.personal.sotwidget

import android.appwidget.AppWidgetHostView
import android.widget.RemoteViews
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class WidgetTypographyTest {
    @Test fun eachTypographyLayoutInflatesWithOriginalMetricIds() {
        val app=RuntimeEnvironment.getApplication()
        val bases=intArrayOf(R.layout.widget_sot_compact,R.layout.widget_sot_ring,R.layout.widget_sot_ring_wide,R.layout.widget_dashboard_small,R.layout.widget_dashboard_standard,R.layout.widget_dashboard_expanded,R.layout.widget_telemetry_small,R.layout.widget_telemetry_expanded)
        for(base in bases) {
            val variants=(0..2).map { WidgetTypography.layout(base,it) }
            assertEquals(3,variants.toSet().size)
            for(layout in variants) {
                val view=RemoteViews(app.packageName,layout).apply(app,AppWidgetHostView(app))
                assertNotNull(view.findViewById<TextView>(if(base==R.layout.widget_telemetry_small || base==R.layout.widget_telemetry_expanded) R.id.telemetry_value else R.id.time_value))
            }
        }
    }
    @Test fun typographyAndGlassFinishPersistIndependently() {
        val app=RuntimeEnvironment.getApplication()
        WidgetPreferences.setTypography(app,701,WidgetPreferences.TYPE_DIGITAL)
        WidgetPreferences.setGlassFinish(app,701,WidgetPreferences.GLASS_AURORA)
        assertEquals(WidgetPreferences.TYPE_DIGITAL,WidgetPreferences.typography(app,701))
        assertEquals(WidgetPreferences.TYPE_CLASSIC,WidgetPreferences.typography(app,702))
        assertEquals(WidgetPreferences.GLASS_AURORA,WidgetPreferences.glassFinish(app,701))
        assertEquals(R.drawable.bg_widget_frosted_glass_pill,SotTheme.widgetBackground(WidgetPreferences.LIQUID_GLASS,WidgetPreferences.CORNER_PILL,WidgetPreferences.GLASS_FROSTED))
        assertEquals(R.drawable.bg_widget_aurora_glass_rounded,SotTheme.widgetBackground(WidgetPreferences.LIQUID_GLASS,WidgetPreferences.CORNER_ROUNDED,WidgetPreferences.GLASS_AURORA))
        WidgetPreferences.clearWidget(app,701)
        assertEquals(WidgetPreferences.TYPE_CLASSIC,WidgetPreferences.typography(app,701))
        assertEquals(WidgetPreferences.GLASS_STANDARD,WidgetPreferences.glassFinish(app,701))
    }
}
