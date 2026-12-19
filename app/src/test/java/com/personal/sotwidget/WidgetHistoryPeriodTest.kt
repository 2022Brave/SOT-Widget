package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class WidgetHistoryPeriodTest {
    @Test fun periodsCycleAndPreserveChronologicalWindow() {
        assertEquals(7,WidgetHistoryPeriod.next(1))
        assertEquals(30,WidgetHistoryPeriod.next(7))
        assertEquals(1,WidgetHistoryPeriod.next(30))
        assertEquals(1,WidgetHistoryPeriod.normalize(-1))
        val now=100L*86_400_000L
        assertTrue(WidgetHistoryPeriod.inWindow(now-7L*86_400_000L,now,7))
        assertFalse(WidgetHistoryPeriod.inWindow(now-8L*86_400_000L,now,7))
        assertFalse(WidgetHistoryPeriod.inWindow(now+1,now,30))
    }
}
