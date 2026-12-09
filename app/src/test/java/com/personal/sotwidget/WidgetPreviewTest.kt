package com.personal.sotwidget

import android.appwidget.AppWidgetHostView
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import android.widget.TextView
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class WidgetPreviewTest {
    @Test fun previewsHaveSampleValuesAndLoadableFallbackImages() {
        val app = RuntimeEnvironment.getApplication()
        for ((layout, id, expected) in listOf(
            Triple(R.layout.widget_preview_compact, R.id.time_value, "05:42:18"),
            Triple(R.layout.widget_preview_ring, R.id.widget_ring_center, "71%"),
            Triple(R.layout.widget_preview_card, R.id.dashboard_battery_value, "64%"),
            Triple(R.layout.widget_preview_battery, R.id.telemetry_value, "64%"),
            Triple(R.layout.widget_preview_charging, R.id.telemetry_value, "18.4 W")
        )) {
            val v = RemoteViews(app.packageName, layout).apply(app, AppWidgetHostView(app))
            assertEquals(expected, v.findViewById<TextView>(id).text.toString())
        }
        for (id in listOf(R.drawable.widget_preview_compact, R.drawable.widget_preview_ring, R.drawable.widget_preview_card,
            R.drawable.widget_preview_battery, R.drawable.widget_preview_charging)) {
            val bitmap = BitmapFactory.decodeResource(app.resources, id)
            assertNotNull(bitmap)
            assertTrue(bitmap.width > 0)
        }
    }
}
