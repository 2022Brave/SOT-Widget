package com.personal.sotwidget

import android.app.usage.UsageEvents.Event
import org.junit.Assert.*
import org.junit.Test

class AppForegroundTimelineTest {
    @Test fun openActivityAndUnrelatedEventsDoNotCreateUsageOrZero() {
        val timeline = AppForegroundTimeline("self")
        timeline.event(10, Event.ACTIVITY_RESUMED, "music", "Player")
        timeline.event(20, Event.ACTIVITY_RESUMED, "other", "Home")
        timeline.event(30, Event.ACTIVITY_PAUSED, "other", "Home")
        timeline.event(40, Event.ACTIVITY_PAUSED, "music", "Different")
        assertNull(timeline.reading("music", 0, 100))
        assertNull(timeline.reading("missing", 0, 100))
        assertEquals(mapOf("other" to 10L), timeline.totals(0, 100))
    }

    @Test fun observedClosingEventOutsideSelectedRangeClipsRatherThanExtrapolates() {
        val timeline = AppForegroundTimeline("self")
        timeline.event(5, Event.ACTIVITY_RESUMED, "music", "Player")
        timeline.event(35, Event.ACTIVITY_PAUSED, "music", "Player")
        assertEquals(10L, timeline.reading("music", 10, 20))
        assertEquals(15L, timeline.reading("music", 20, 40))
        assertNull(timeline.reading("music", 35, 60))
        assertEquals(mapOf("music" to 10L), timeline.totals(10, 20))
    }

    @Test fun onePackageNeverCountsTwoResumedClassesTwiceAndOtherPackagesMayOverlap() {
        val timeline = AppForegroundTimeline("self")
        timeline.event(10, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(15, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(20, Event.ACTIVITY_RESUMED, "a", "Two")
        timeline.event(25, Event.ACTIVITY_RESUMED, "b", "One")
        timeline.event(30, Event.ACTIVITY_PAUSED, "a", "One")
        timeline.event(35, Event.ACTIVITY_STOPPED, "a", "One")
        timeline.event(40, Event.ACTIVITY_PAUSED, "a", "Two")
        timeline.event(45, Event.ACTIVITY_PAUSED, "b", "One")
        assertEquals(mapOf("a" to 30L, "b" to 20L), timeline.totals(0, 100))
    }

    @Test fun screenOffClosesKnownActivityWithoutReopeningItOnWake() {
        val timeline = AppForegroundTimeline("self")
        timeline.event(10, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(20, Event.SCREEN_NON_INTERACTIVE)
        timeline.event(30, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(40, Event.SCREEN_INTERACTIVE)
        timeline.event(50, Event.ACTIVITY_PAUSED, "a", "One")
        assertEquals(10L, timeline.reading("a", 0, 100))
        assertNull(timeline.reading("a", 20, 100))
        timeline.event(60, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(80, Event.DEVICE_SHUTDOWN)
        assertEquals(30L, timeline.reading("a", 0, 100))
    }

    @Test fun startupOrMissingStartupNeverClosesUnresolvedPriorBootActivity() {
        val timeline = AppForegroundTimeline("self", bootAt = 100)
        timeline.event(10, Event.ACTIVITY_RESUMED, "old", "One")
        timeline.event(105, Event.ACTIVITY_PAUSED, "old", "One")
        timeline.event(110, Event.ACTIVITY_RESUMED, "new", "One")
        timeline.event(120, Event.DEVICE_STARTUP)
        timeline.event(130, Event.ACTIVITY_PAUSED, "new", "One")
        timeline.event(140, Event.ACTIVITY_RESUMED, "self", "Main")
        timeline.event(150, Event.ACTIVITY_PAUSED, "self", "Main")
        assertTrue(timeline.totals(0, 200).isEmpty())
    }

    @Test fun explicitShutdownClosesPreviousBootButLateEventsCannotExtendIt() {
        val timeline = AppForegroundTimeline("self", bootAt = 100)
        timeline.event(10, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(30, Event.DEVICE_SHUTDOWN)
        timeline.event(110, Event.DEVICE_STARTUP)
        timeline.event(120, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(125, Event.ACTIVITY_PAUSED, "a", "One")
        timeline.event(115, Event.ACTIVITY_RESUMED, "a", "One")
        timeline.event(150, Event.ACTIVITY_PAUSED, "a", "One")
        assertEquals(25L, timeline.reading("a", 0, 200))
    }
}
