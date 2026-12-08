package com.personal.sotwidget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.widget.Button
import android.widget.RemoteViews
import androidx.core.view.descendants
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
        val providers = listOf(SotCompactWidgetProvider::class.java, SotRingWidgetProvider::class.java,
            SotCardWidgetProvider::class.java)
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
            root.descendants.filterIsInstance<Button>().single { it.text == "SAVE WIDGET" }.performClick()
            val result = shadowOf(activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(id, result.resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
            val update = shadowOf(app).broadcastIntents.last { it.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE }
            assertEquals(component, update.component)
            assertArrayEquals(intArrayOf(id), update.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS))
            controller.pause().stop().destroy()
        }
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
        }
    }
}
