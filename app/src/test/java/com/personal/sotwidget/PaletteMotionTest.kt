package com.personal.sotwidget

import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class PaletteMotionTest {
    @Test fun lightAndDarkChangesDoNotBlendIncompatibleContrast() {
        assertFalse(PaletteMotion.canBlend(WidgetPreferences.LIGHT, WidgetPreferences.LIQUID_GLASS))
        assertFalse(PaletteMotion.canBlend(WidgetPreferences.AMOLED, WidgetPreferences.LIGHT))
        assertTrue(PaletteMotion.canBlend(WidgetPreferences.AMOLED, WidgetPreferences.LIQUID_GLASS))
        assertTrue(PaletteMotion.canBlend(WidgetPreferences.LIGHT, WidgetPreferences.LIGHT))
    }
    @Test fun blendingPreservesEndpointsAndClampsFraction() {
        assertEquals(Color.RED, PaletteMotion.blend(Color.RED, Color.BLUE, -1f))
        assertEquals(Color.BLUE, PaletteMotion.blend(Color.RED, Color.BLUE, 2f))
    }
    @Test fun blurRespectsBatterySaverAndHardwareSupport() {
        assertEquals(0, GlassDialogs.blurRadius(3f,true,true))
        assertEquals(0, GlassDialogs.blurRadius(3f,false,false))
        assertEquals(72, GlassDialogs.blurRadius(3f,false,true))
        assertEquals(96, GlassDialogs.blurRadius(8f,false,true))
    }
}
