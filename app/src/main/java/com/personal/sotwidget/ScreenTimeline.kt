package com.personal.sotwidget

import android.app.usage.UsageEvents

/** Recorded screen-on time is a lower bound when Android's event history has gaps. */
data class ScreenTimeReading(val millis: Long? = null, val complete: Boolean = false, val live: Boolean = false)

/**
 * One conservative screen-event interpreter for dashboard, widgets, and analytics.
 * A missing transition is not an off event. Startup never closes a pre-reboot
 * session: Android can omit the last shutdown event. No interval is inferred
 * before the first known state, or after a mismatched live state.
 */
internal class ScreenTimeline(private val bootAt: Long? = null) {
    private data class Interval(val from: Long, val to: Long, val interactive: Boolean)
    private val intervals = mutableListOf<Interval>()
    private var state: Boolean? = null
    private var since = 0L
    private var last = -1L
    private var liveEnd: Long? = null
    private var liveOn = false

    fun event(timestamp: Long, type: Int) {
        if (type != UsageEvents.Event.SCREEN_INTERACTIVE &&
            type != UsageEvents.Event.SCREEN_NON_INTERACTIVE &&
            type != UsageEvents.Event.DEVICE_SHUTDOWN &&
            type != UsageEvents.Event.DEVICE_STARTUP) return
        if (timestamp < 0L || timestamp < last) return
        // The current boot is also a boundary if the persisted startup event was lost.
        if (bootAt != null && since < bootAt && timestamp >= bootAt) {
            state = null
            since = bootAt
        }
        last = timestamp
        when (type) {
            UsageEvents.Event.DEVICE_STARTUP -> {
                // Unlike a shutdown timestamp, startup says nothing about when the previous device powered off.
                state = null
                since = timestamp
            }
            UsageEvents.Event.DEVICE_SHUTDOWN -> {
                close(timestamp)
                state = null
                since = timestamp
            }
            else -> {
                val next = type == UsageEvents.Event.SCREEN_INTERACTIVE
                if (state != next) {
                    close(timestamp)
                    state = next
                    since = timestamp
                }
            }
        }
    }

    // Only used for a query reaching the actual present, not a historical range end.
    fun finishLive(now: Long, interactive: Boolean, bootAt: Long) {
        if (now < last || state != interactive || since < bootAt || state == null) return
        close(now)
        liveEnd = now
        liveOn = interactive
        since = now
    }

    private fun close(end: Long) {
        val known = state ?: return
        if (end > since) intervals.add(Interval(since, end, known))
    }

    fun reading(start: Long, end: Long): ScreenTimeReading {
        if (start >= end) return ScreenTimeReading()
        var covered = 0L
        var total = 0L
        intervals.forEach { v ->
            val overlap = (minOf(end, v.to) - maxOf(start, v.from)).coerceAtLeast(0L)
            covered += overlap
            if (v.interactive) total += overlap
        }
        val live = liveOn && liveEnd == end
        return ScreenTimeReading(total.takeIf { covered > 0L || live }, covered == end - start, live)
    }
}
