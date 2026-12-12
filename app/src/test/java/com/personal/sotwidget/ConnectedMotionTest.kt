package com.personal.sotwidget

import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class ConnectedMotionTest {
    @Test fun connectedScaleIsBoundedAndHandlesUnmeasuredViews() {
        assertEquals(.5f, ConnectedCardMotion.scale(100,200),0f)
        assertEquals(1f, ConnectedCardMotion.scale(100,0),0f)
        assertEquals(.22f, ConnectedCardMotion.scale(1,1000),0f)
        assertEquals(1.6f, ConnectedCardMotion.scale(1000,1),0f)
    }
    @Test fun reducedMotionNavigationSnapsAndRejectsInvalidSelection() {
        val app=RuntimeEnvironment.getApplication()
        MotionPolicy.setPrefersMotion(app,false)
        val nav=GlassNavigation(app)
        repeat(5) { nav.addView(View(app)) }
        nav.selectTab(2,true)
        assertEquals(2,nav.selectedTab())
        assertEquals(2f,nav.indicatorPosition(),0f)
        nav.selectTab(4,true)
        nav.selectTab(9,true)
        assertEquals(4,nav.selectedTab())
        assertEquals(4f,nav.indicatorPosition(),0f)
    }
}
