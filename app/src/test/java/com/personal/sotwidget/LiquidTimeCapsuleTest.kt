package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class LiquidTimeCapsuleTest {
    @Test fun springHasBoundedOvershootAndSettles() {
        assertEquals(0f, LiquidTimeCapsule.spring(0f), 0f)
        assertEquals(1f, LiquidTimeCapsule.spring(1f), 0f)
        val samples = (0..100).map { LiquidTimeCapsule.spring(it / 100f) }
        assertTrue(samples.any { it > 1f })
        assertTrue(samples.all { it in 0f..1.08f })
    }
    @Test fun reducedMotionPreservesRealReadingAndExpansionState() {
        val app = RuntimeEnvironment.getApplication()
        MotionPolicy.setPrefersMotion(app, false)
        val view = LiquidTimeCapsule(app, SotTheme.colors(WidgetPreferences.AMOLED), SotTheme.accent(WidgetPreferences.ACCENT_CYAN))
        var changed = false
        view.onExpansionChanged = { changed = it }
        view.setReading("TODAY", "05:42:18")
        view.setExpanded(true)
        assertTrue(view.expanded)
        assertTrue(changed)
        assertTrue(view.contentDescription.toString().contains("05:42:18"))
        view.setReading("SINCE LAST CHARGE", "No charge data")
        assertTrue(view.contentDescription.toString().contains("No charge data"))
        view.performClick()
        assertFalse(view.expanded)
        assertFalse(changed)
    }
}
