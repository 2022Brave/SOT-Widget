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
    @Test fun weeklyDatesPreserveMissingTodayAndHistoricalDays() {
        val today = LocalDate.of(2026, 12, 9)
        val zone = ZoneId.of("Asia/Kolkata")
        val prior = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val slices = listOf(UsageSlice(AnalyticsBucket("08 Dec", prior, prior + 86_400_000L), 0L, true))
        val week = UsageAnalytics.asWeek(today, slices, zone)
        assertEquals(7, week.size)
        assertEquals(today.minusDays(6), week.first().date)
        assertEquals(0L, week[5].millis)
        assertTrue(week[5].complete)
        assertEquals(today, week.last().date)
        assertNull(week.last().millis)
        assertFalse(week.last().complete)
    }

    @Test(expected = IllegalArgumentException::class)
    fun customRangeCannotExceedThirtyDays() {
        AnalyticsRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))
    }
}
