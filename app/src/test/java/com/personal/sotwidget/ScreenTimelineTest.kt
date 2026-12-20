package com.personal.sotwidget

import android.app.usage.UsageEvents.Event
import org.junit.Assert.*
import org.junit.Test

class ScreenTimelineTest {
    @Test fun missingRecordsAreNotZeroOrALiveTimer() {
        val timeline = ScreenTimeline()
        timeline.finishLive(1000, true, 0)
        assertEquals(ScreenTimeReading(), timeline.reading(100, 1000))
    }

    @Test fun observedScreenOffIsAnActualZeroAndComplete() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_NON_INTERACTIVE)
        timeline.finishLive(1000, false, 0)
        assertEquals(ScreenTimeReading(0L, true, false), timeline.reading(100, 1000))
    }

    @Test fun observedIntervalsClipAcrossMidnightAndDoNotDoubleCountDuplicateEvents() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        timeline.event(150, Event.SCREEN_INTERACTIVE)
        timeline.event(300, Event.SCREEN_NON_INTERACTIVE)
        timeline.event(400, Event.SCREEN_INTERACTIVE)
        timeline.finishLive(500, true, 0)
        assertEquals(ScreenTimeReading(100L, true, false), timeline.reading(200, 400))
        assertEquals(ScreenTimeReading(100L, true, true), timeline.reading(400, 500))
        assertEquals(ScreenTimeReading(300L, false, true), timeline.reading(0, 500))
    }

    @Test fun shutdownAndStartupNeverCountTimeBetweenBoots() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        timeline.event(200, Event.DEVICE_SHUTDOWN)
        timeline.event(800, Event.DEVICE_STARTUP)
        timeline.event(900, Event.SCREEN_INTERACTIVE)
        timeline.finishLive(1000, true, 800)
        assertEquals(ScreenTimeReading(200L, false, true), timeline.reading(100, 1000))
        assertNull(timeline.reading(300, 700).millis)
    }

    @Test fun missingShutdownNeverExtendsAStaleSessionToNextStartup() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        timeline.event(800, Event.DEVICE_STARTUP)
        timeline.event(900, Event.SCREEN_NON_INTERACTIVE)
        timeline.finishLive(1000, false, 800)
        assertEquals(ScreenTimeReading(0L, false, false), timeline.reading(100, 1000))
    }

    @Test fun currentBootBoundaryAlsoProtectsWhenStartupEventIsMissing() {
        val timeline = ScreenTimeline(800)
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        timeline.event(900, Event.SCREEN_NON_INTERACTIVE)
        timeline.finishLive(1000, false, 800)
        assertEquals(ScreenTimeReading(0L, false, false), timeline.reading(100, 1000))
    }

    @Test fun mismatchedCurrentStateCannotExtendOrAnimateTheUnobservedTail() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        timeline.event(200, Event.SCREEN_NON_INTERACTIVE)
        timeline.event(300, Event.SCREEN_INTERACTIVE)
        timeline.finishLive(1000, false, 0)
        assertEquals(ScreenTimeReading(100L, false, false), timeline.reading(100, 1000))
        assertNull(timeline.reading(300, 1000).millis)
    }

    @Test fun historicalTailNeedsExplicitLaterEvidence() {
        val timeline = ScreenTimeline()
        timeline.event(100, Event.SCREEN_INTERACTIVE)
        assertNull(timeline.reading(100, 200).millis)
        timeline.event(250, Event.SCREEN_NON_INTERACTIVE)
        assertEquals(ScreenTimeReading(100L, true, false), timeline.reading(100, 200))
    }

    @Test fun partialHistoryIsNotACompleteComparisonPeriod() {
        val timeline = ScreenTimeline()
        timeline.event(300, Event.SCREEN_NON_INTERACTIVE)
        timeline.event(600, Event.SCREEN_INTERACTIVE)
        timeline.finishLive(700, true, 0)
        assertEquals(ScreenTimeReading(100L, false, true), timeline.reading(100, 700))
    }
}
