package com.personal.sotwidget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.widget.Button
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.view.descendants
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetPlacementTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun saveRequestsFirstUpdateForOnlyTheConfiguredWidget() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val providers = listOf(SotCompactWidgetProvider::class.java, SotRingWidgetProvider::class.java,
            SotCardWidgetProvider::class.java, BatteryInsightsWidgetProvider::class.java,
            ChargingInsightsWidgetProvider::class.java)
        for ((index, receiver) in providers.withIndex()) {
            val id = 100 + index
            val component = ComponentName(app, receiver)
            val configure = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            val controller = Robolectric.buildActivity(WidgetConfigActivity::class.java, configure)
            val activity = controller.get()
            val manager = AppWidgetManager.getInstance(activity)
            shadowOf(manager).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = component })
            controller.setup()
            val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val save = root.descendants.filterIsInstance<Button>().single { it.text == "SAVE WIDGET" }
            val footer = save.parent as android.widget.LinearLayout
            val shell = footer.parent as android.widget.LinearLayout
            assertTrue(shell.getChildAt(0) is android.widget.ScrollView)
            assertEquals(footer, shell.getChildAt(1))
            val telemetry = receiver == BatteryInsightsWidgetProvider::class.java || receiver == ChargingInsightsWidgetProvider::class.java
            if (telemetry) {
                root.descendants.filterIsInstance<android.widget.RadioButton>()
                    .single { it.text == "Last 7 days" }.performClick()
            }
            save.performClick()
            if (telemetry) assertEquals(7, WidgetPreferences.telemetryPeriod(app, id))
            val result = shadowOf(activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(id, result.resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
            val update = shadowOf(app).broadcastIntents.last { it.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE }
            assertEquals(component, update.component)
            assertArrayEquals(intArrayOf(id), update.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS))
            shadowOf(Looper.getMainLooper()).idle()
            val rendered = shadowOf(manager).getViewFor(id)
            assertEquals(receiver.simpleName, if (telemetry) R.id.telemetry_root else R.id.widget_root, rendered.id)
            if (telemetry) {
                assertEquals(if (receiver == BatteryInsightsWidgetProvider::class.java) "BATTERY INSIGHTS" else "CHARGING LIVE",
                    rendered.findViewById<TextView>(R.id.telemetry_title).text.toString())
            } else {
                assertEquals(if (receiver == SotCardWidgetProvider::class.java) SotCalculator.modeLabel(WidgetPreferences.SINCE_MIDNIGHT) else WidgetSizing.periodLabel(WidgetPreferences.SINCE_MIDNIGHT, false, true),
                    rendered.findViewById<TextView>(R.id.period_label).text.toString())
            }
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun foreignProviderUpdatesCannotOverwriteBoundWidget() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val manager = AppWidgetManager.getInstance(app)
        val id = 801
        val component = ComponentName(app, SotCompactWidgetProvider::class.java)
        shadowOf(manager).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = component })
        SotCompactWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        BatteryInsightsWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        ChargingInsightsWidgetProvider().onAppWidgetOptionsChanged(app, manager, id, android.os.Bundle())
        SotRingWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        assertEquals(R.id.widget_root, shadowOf(manager).getViewFor(id).id)
        val mode = WidgetPreferences.trackingMode(app, id)
        SotCardWidgetProvider().onReceive(app, Intent(BaseSotWidgetProvider.ACTION_CYCLE_MODE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        assertEquals(mode, WidgetPreferences.trackingMode(app, id))
    }

    @Test
    fun unboundWidgetCannotCompleteConfiguration() {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 456)
        val activity = Robolectric.buildActivity(WidgetConfigActivity::class.java, intent).create().get()
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    }

    @Test
    fun widgetLayoutsInflateThroughRemoteViews() {
        val layouts = listOf(R.layout.widget_sot_compact, R.layout.widget_sot_ring,
            R.layout.widget_sot_card, R.layout.widget_sot_wide)
        for (layout in layouts) {
            val views = RemoteViews(app.packageName, layout)
            val root = views.apply(app, AppWidgetHostView(app))
            assertEquals(app.resources.getResourceEntryName(layout), R.id.widget_root, root.id)
            assertTrue(root.findViewById<android.widget.Chronometer>(R.id.time_value) != null)
            assertTrue(root.findViewById<TextView>(R.id.period_label) != null)
            assertTrue(root.findViewById<TextView>(R.id.time_placeholder) != null)
            if (layout == R.layout.widget_sot_card || layout == R.layout.widget_sot_wide) {
                for (id in listOf(R.id.widget_timer_caption, R.id.battery_summary, R.id.battery_detail, R.id.battery_extra,
                    R.id.today_metric, R.id.period_metric, R.id.widget_cycle, R.id.widget_refresh)) {
                    assertTrue("Missing required card field $id", root.findViewById<TextView>(id) != null)
                }
            }
            if (layout == R.layout.widget_sot_ring) {
                assertTrue(root.findViewById<android.widget.FrameLayout>(R.id.widget_ring_container) != null)
                assertTrue(root.findViewById<TextView>(R.id.widget_ring_center) != null)
            }
        }
    }
}
