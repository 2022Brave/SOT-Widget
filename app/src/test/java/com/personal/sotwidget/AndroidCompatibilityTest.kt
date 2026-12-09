package com.personal.sotwidget

import android.appwidget.AppWidgetHostView
import android.widget.RemoteViews
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 33, 35])
class AndroidCompatibilityTest {
    @Test fun launcherLayoutsInflateAcrossSupportedAndroidVersions() {
        val app = RuntimeEnvironment.getApplication()
        for (layout in listOf(R.layout.widget_sot_compact, R.layout.widget_sot_ring,
            R.layout.widget_sot_card, R.layout.widget_sot_wide, R.layout.widget_sot_ring_wide, R.layout.widget_dashboard_small,
            R.layout.widget_dashboard_standard, R.layout.widget_dashboard_expanded)) {
            val root = RemoteViews(app.packageName, layout).apply(app, AppWidgetHostView(app))
            assertEquals(R.id.widget_root, root.id)
            assertNotNull(root.findViewById<android.widget.Chronometer>(R.id.time_value))
        }
    }
}
