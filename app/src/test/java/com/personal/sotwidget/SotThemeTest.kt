package com.personal.sotwidget

import androidx.core.graphics.ColorUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SotThemeTest {
    @Test fun fiveThemesHaveDistinctBackgroundsAndReadableText() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(5, SotTheme.choices.size)
        val ids = mutableSetOf<Int>()
        for ((_, theme) in SotTheme.choices) {
            val colors = SotTheme.colors(theme)
            assertTrue(ColorUtils.calculateContrast(colors.primary, colors.panel) >= 4.5)
            assertTrue(ColorUtils.calculateContrast(colors.secondary, colors.panel) >= 4.5)
            for (accent in WidgetPreferences.ACCENT_CYAN..WidgetPreferences.ACCENT_AMBER) {
                assertTrue(ColorUtils.calculateContrast(SotTheme.readableAccent(theme, accent), colors.panel) >= 4.5)
            }
            for (corner in WidgetPreferences.CORNER_SOFT..WidgetPreferences.CORNER_PILL) {
                val id = SotTheme.widgetBackground(theme, corner)
                assertTrue(ids.add(id))
                assertNotNull(app.getDrawable(id))
            }
        }
    }

    @Test fun themePreferencesKeepExistingIdsAndPerWidgetOverrides() {
        val app = RuntimeEnvironment.getApplication()
        val previous = WidgetPreferences.theme(app)
        try {
            WidgetPreferences.setTheme(app, WidgetPreferences.NEO_PIXEL)
            assertEquals(WidgetPreferences.NEO_PIXEL, WidgetPreferences.theme(app, 9001))
            WidgetPreferences.setTheme(app, 9001, WidgetPreferences.LUMINOUS)
            WidgetPreferences.setTheme(app, WidgetPreferences.LIGHT)
            assertEquals(WidgetPreferences.LUMINOUS, WidgetPreferences.theme(app, 9001))
            assertEquals(WidgetPreferences.LIGHT, WidgetPreferences.theme(app, 9002))
        } finally {
            WidgetPreferences.clearWidget(app, 9001)
            WidgetPreferences.setTheme(app, previous)
        }
    }
}
