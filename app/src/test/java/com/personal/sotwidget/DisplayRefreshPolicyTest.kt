package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class DisplayRefreshPolicyTest {
    @Test fun highestModeDoesNotChangeResolution() {
        val current = DisplayRefreshPolicy.Mode(1440, 3200, 60f)
        val modes = listOf(
            DisplayRefreshPolicy.Mode(1440, 3200, 120f),
            DisplayRefreshPolicy.Mode(1080, 2400, 165f),
            DisplayRefreshPolicy.Mode(1440, 3200, 90f)
        )
        assertEquals(120f, DisplayRefreshPolicy.highestSameResolution(current, modes)!!, 0.01f)
    }

    @Test fun futureRatesAndFallbackAreNotHardcoded() {
        val current = DisplayRefreshPolicy.Mode(1080, 2400, 60f)
        assertEquals(165f, DisplayRefreshPolicy.highestSameResolution(current, listOf(
            DisplayRefreshPolicy.Mode(1080, 2400, 165f)))!!, 0.01f)
        assertEquals(60f, DisplayRefreshPolicy.highestSameResolution(current, emptyList())!!, 0.01f)
        assertNull(DisplayRefreshPolicy.highestSameResolution(current.copy(rate = Float.NaN), emptyList()))
    }
}
