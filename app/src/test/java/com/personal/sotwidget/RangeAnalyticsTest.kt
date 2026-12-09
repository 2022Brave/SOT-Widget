package com.personal.sotwidget

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RangeAnalyticsTest {
    @Test fun rangeIncludesBothDatesAndPreviousRangeDoesNotOverlap() {
        val today = LocalDate.of(2026, 12, 9)
        val range = AnalyticsRange.recent(7, today)
        assertEquals(7, range.count)
        assertEquals(LocalDate.of(2026, 12, 3), range.first)
        assertEquals(range.first.minusDays(1), range.previous().last)
    }
    @Test fun dayBucketsRespectDaylightSavingAndClipToday() {
        val zone = ZoneId.of("America/New_York")
        val day = LocalDate.of(2026, 3, 8)
        val range = AnalyticsRange(day, day)
        assertEquals(23, RangeAnalytics.buckets(range, Long.MAX_VALUE, zone).size)
        assertEquals(2, RangeAnalytics.buckets(range, range.start(zone) + 5_400_000, zone).size)
    }
    @Test fun intervalOverlapNeverCountsOutsideRange() {
        assertEquals(10L, RangeAnalytics.overlap(0, 30, 10, 20))
        assertEquals(0L, RangeAnalytics.overlap(0, 10, 10, 20))
    }
    @Test(expected = IllegalArgumentException::class)
    fun customRangeCannotExceedThirtyDays() {
        AnalyticsRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))
    }
}
