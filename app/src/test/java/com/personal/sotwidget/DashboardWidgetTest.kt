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
        assertEquals(DashboardWidget.Tier.EXPANDED, DashboardWidget.tier(300, 310))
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
        assertEquals(android.view.View.VISIBLE, root.findViewById<android.widget.ListView>(R.id.dashboard_app_list).visibility)
        assertEquals(android.view.View.GONE, root.findViewById<TextView>(R.id.dashboard_apps).visibility)
        val row = DashboardWidget.appRow(app, AppSot("Sample app", "test.app", 60000L), 1, 60000L,
            WidgetPreferences.AMOLED, SotTheme.accent(WidgetPreferences.ACCENT_CYAN)).apply(app, AppWidgetHostView(app))
        assertEquals("Sample app", row.findViewById<TextView>(R.id.dashboard_app_name).text.toString())
        assertEquals(SotCalculator.formattedTime(60000L), row.findViewById<TextView>(R.id.dashboard_app_duration).text.toString())
        assertEquals("Today, selected", root.findViewById<TextView>(R.id.dashboard_today_filter).contentDescription)
    }
    @Test fun chargePeriodPausesWhenConnectionStateIsUnavailable() {
        val app = RuntimeEnvironment.getApplication()
        val unknown = BatterySnapshot(64, 0, 0, 3800, -1, 31f, 0, -1, -1, "On battery", false)
        val root = DashboardWidget.render(app, 1011, DashboardWidget.Tier.STANDARD,
            WidgetPreferences.AMOLED, SotTheme.accent(WidgetPreferences.ACCENT_CYAN),
            WidgetPreferences.CORNER_ROUNDED, WidgetPreferences.SINCE_FULL_CHARGE,
            true, false, 3600000L, 3600000L, true, unknown, emptyList(), emptyList())
            .apply(app, AppWidgetHostView(app))
        assertEquals("CHARGE STATE", root.findViewById<TextView>(R.id.period_label).text.toString())
        assertEquals("Unavailable", root.findViewById<TextView>(R.id.time_placeholder).text.toString())
        assertEquals(android.view.View.GONE, root.findViewById<android.widget.Chronometer>(R.id.time_value).visibility)
    }
    @Test fun missingUsageRecordsDoNotShowAZeroOrRunningChronometer() {
        val app = RuntimeEnvironment.getApplication()
        val snapshot = BatterySnapshot(64, 0, 0, 3800, -1, 31f, 0, -1, -1, "On battery")
        val root = DashboardWidget.render(app, 1012, DashboardWidget.Tier.EXPANDED,
            WidgetPreferences.AMOLED, SotTheme.accent(WidgetPreferences.ACCENT_CYAN),
            WidgetPreferences.CORNER_ROUNDED, WidgetPreferences.SINCE_MIDNIGHT,
            true, false, null, null, false, snapshot,
            listOf(DailySot("Mon", null, false), DailySot("Tue", 60000L, false)), emptyList())
            .apply(app, AppWidgetHostView(app))
        assertEquals("No records", root.findViewById<TextView>(R.id.time_placeholder).text.toString())
        assertEquals(android.view.View.GONE, root.findViewById<android.widget.Chronometer>(R.id.time_value).visibility)
        assertEquals("Goal unavailable", root.findViewById<TextView>(R.id.dashboard_goal_label).text.toString())
        assertEquals("Recorded: 0h 1m", root.findViewById<TextView>(R.id.dashboard_chart_total).text.toString())
        assertTrue(root.findViewById<android.widget.ImageView>(R.id.dashboard_chart).contentDescription.toString().contains("Mon No records"))
    }
}
