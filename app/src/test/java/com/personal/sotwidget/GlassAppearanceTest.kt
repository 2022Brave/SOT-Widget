package com.personal.sotwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class GlassAppearanceTest {
    @Test fun shaderRequiresSupportedHardwareAndOptInPreference() {
        assertFalse(GlassAppearance.canUseShader(31,true,true,false))
        assertFalse(GlassAppearance.canUseShader(35,false,true,false))
        assertFalse(GlassAppearance.canUseShader(35,true,false,false))
        assertFalse(GlassAppearance.canUseShader(35,true,true,true))
        assertTrue(GlassAppearance.canUseShader(35,true,true,false))
    }
    @Test fun preferenceAndSoftwareFallbackRemainFunctional() {
        val app=RuntimeEnvironment.getApplication()
        assertTrue(GlassAppearance.enhanced(app))
        GlassAppearance.setEnhanced(app,false)
        assertFalse(GlassAppearance.enhanced(app))
        val colors=SotTheme.colors(WidgetPreferences.LIQUID_GLASS)
        val bitmap=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888)
        for(tinted in listOf(false,true)) {
            val drawable=GlassSurfaceDrawable(app,colors,Color.CYAN,21f,tinted)
            drawable.setBounds(0,0,200,100)
            drawable.draw(Canvas(bitmap))
            drawable.setBounds(0,0,0,0)
            drawable.draw(Canvas(bitmap))
        }
    }
}
