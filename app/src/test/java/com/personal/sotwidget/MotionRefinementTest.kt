package com.personal.sotwidget

import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class MotionRefinementTest {
    @Test fun opacityMappingMatchesWidgetPreferences() {
        val activity = Robolectric.buildActivity(WidgetConfigActivity::class.java).get()
        assertEquals(89, activity.opacityAlpha(0))
        assertEquals(255, activity.opacityAlpha(65))
        assertEquals(89, activity.opacityAlpha(-1))
        assertEquals(255, activity.opacityAlpha(100))
        assertTrue((0 until 65).all { activity.opacityAlpha(it) < activity.opacityAlpha(it+1) })
    }

    @Test fun reducedMotionLeavesTelemetryAndSliderInStableState() {
        val app=RuntimeEnvironment.getApplication()
        val old=MotionPolicy.prefersMotion(app)
        try {
            MotionPolicy.setPrefersMotion(app,false)
            val view=View(app)
            view.translationY=10f
            view.alpha=.5f
            MotionPolicy.metricChange(view)
            assertEquals(1f,view.alpha,0f)
            assertEquals(0f,view.translationY,0f)
            view.scaleX=1.1f
            MotionPolicy.sliderPress(view,true)
            assertEquals(1f,view.scaleX,0f)
        } finally {
            MotionPolicy.setPrefersMotion(app,old)
        }
    }
}
