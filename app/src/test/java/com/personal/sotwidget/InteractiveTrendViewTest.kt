package com.personal.sotwidget

import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InteractiveTrendViewTest {
    @Test fun selectionShowsRecordedValueAndMissingDataSeparately() {
        val chart = InteractiveTrendView(RuntimeEnvironment.getApplication(), listOf(
            TrendPoint("Mon", 0f, "0%", "Recorded zero"),
            TrendPoint("Tue", null, "No samples", "Missing reading"),
            TrendPoint("Wed", 80f, "80%", "Last recorded level")
        ), SotTheme.colors(WidgetPreferences.AMOLED), SotTheme.accent(WidgetPreferences.ACCENT_CYAN), 100f)
        assertEquals(2, chart.selectedIndex)
        assertEquals("80%", (chart.getChildAt(0) as TextView).text.toString())
        val columns = chart.getChildAt(2) as LinearLayout
        columns.getChildAt(1).performClick()
        assertEquals(1, chart.selectedIndex)
        assertEquals("No samples", (chart.getChildAt(0) as TextView).text.toString())
        assertTrue(columns.getChildAt(1).isSelected)
        assertFalse(columns.getChildAt(2).isSelected)
        assertEquals("Dashed bars · no records", (chart.getChildAt(3) as TextView).text.toString())
        val zeroTrack = (columns.getChildAt(0) as LinearLayout).getChildAt(0)
        val missingTrack = (columns.getChildAt(1) as LinearLayout).getChildAt(0)
        assertNotEquals((zeroTrack.background as android.graphics.drawable.GradientDrawable).color?.defaultColor,
            (missingTrack.background as android.graphics.drawable.GradientDrawable).color?.defaultColor)
        assertEquals(0f, chart.fraction(null), 0f)
        assertEquals(0f, chart.fraction(0f), 0f)
        assertEquals(0.8f, chart.fraction(80f), 0.001f)
        chart.select(0)
        assertEquals("0%", (chart.getChildAt(0) as TextView).text.toString())
    }
}
