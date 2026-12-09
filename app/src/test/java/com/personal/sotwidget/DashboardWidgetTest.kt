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
class DashboardWidgetTest {
    @Test fun sizeBucketsRevealAdditionalContent() {
        assertEquals(DashboardWidget.Tier.SMALL, DashboardWidget.tier(260, 100))
        assertEquals(DashboardWidget.Tier.STANDARD, DashboardWidget.tier(300, 180))
        assertEquals(DashboardWidget.Tier.EXPANDED, DashboardWidget.tier(300, 270))
        assertEquals(DashboardWidget.Tier.SMALL, DashboardWidget.tier(180, 270))
    }

    @Test fun renderedExpandedDashboardUsesActualValuesAndFilterLabels() {
        val app = RuntimeEnvironment.getApplication()
        val id = 1010
        val snapshot = BatterySnapshot(64, 0, 0, 3800, -1, 31f, 0, -1, -1, "On battery")
        val views = DashboardWidget.render(app, id, DashboardWidget.Tier.EXPANDED,
            WidgetPreferences.AMOLED, SotTheme.accent(WidgetPreferences.ACCENT_CYAN),
            WidgetPreferences.CORNER_ROUNDED, WidgetPreferences.SINCE_MIDNIGHT,
            true, false, 3600000L, 3600000L, false, snapshot,
            listOf(DailySot("Mon", 3600000L)), listOf(AppSot("Sample app", "test.app", 60000L)))
        val root = views.apply(app, AppWidgetHostView(app))
        assertEquals("64%", root.findViewById<TextView>(R.id.dashboard_battery_value).text.toString())
        assertEquals("1h 0m", root.findViewById<TextView>(R.id.dashboard_chart_total).text.toString())
        assertTrue(root.findViewById<TextView>(R.id.dashboard_apps).text.contains("Sample app"))
        assertEquals("Today, selected", root.findViewById<TextView>(R.id.dashboard_today_filter).contentDescription)
    }
}
