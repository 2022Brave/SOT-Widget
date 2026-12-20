package com.personal.sotwidget

import android.app.usage.UsageEvents

/**
 * Lower-bound foreground activity time from paired observations.
 *
 * An unrelated event is not evidence of zero use. A query cutoff is not an
 * activity pause. Keep a package active while any observed activity is resumed,
 * and close its interval only on a matching lifecycle event or a documented
 * screen-off/shutdown boundary. Never extend an unresolved tail across boot.
 */
internal class AppForegroundTimeline(private val excludedPackage: String, private val bootAt: Long? = null) {
    private data class Active(val start: Long, val classes: MutableSet<String>)
    private data class Interval(val start: Long, val end: Long)
    private val active = mutableMapOf<String, Active>()
    private val intervals = mutableMapOf<String, MutableList<Interval>>()
    private var last = -1L
    private var screenInteractive: Boolean? = null

    fun event(time: Long, type: Int, pkg: String = "", cls: String = "") {
        if (time < 0L || time < last) return
        if (bootAt != null && last < bootAt && time >= bootAt) {
            active.clear()
            screenInteractive = null
        }
        last = time
        when (type) {
            UsageEvents.Event.DEVICE_STARTUP -> {
                // Startup cannot tell us when a missing shutdown/pause occurred.
                active.clear()
                screenInteractive = null
            }
            UsageEvents.Event.DEVICE_SHUTDOWN -> {
                finishAll(time)
                screenInteractive = null
            }
            UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                finishAll(time)
                screenInteractive = false
            }
            UsageEvents.Event.SCREEN_INTERACTIVE -> screenInteractive = true
            UsageEvents.Event.ACTIVITY_RESUMED -> {
                if (pkg.isBlank() || pkg == excludedPackage || screenInteractive == false) return
                val previous = active[pkg]
                if (previous == null) active[pkg] = Active(time, mutableSetOf(cls))
                else previous.classes.add(cls)
            }
            UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                val previous = active[pkg] ?: return
                // A pause/stop from a different activity does not end this one.
                if (previous.classes.remove(cls) && previous.classes.isEmpty()) finish(pkg, time)
            }
        }
    }

    private fun finishAll(time: Long) = active.keys.toList().forEach { finish(it, time) }

    private fun finish(pkg: String, time: Long) {
        val previous = active.remove(pkg) ?: return
        if (time > previous.start) intervals.getOrPut(pkg) { mutableListOf() }
            .add(Interval(previous.start, time))
    }

    private fun recorded(pkg: String, from: Long, to: Long): Long =
        if (from >= to) 0L else intervals[pkg].orEmpty().sumOf {
            (minOf(it.end, to) - maxOf(it.start, from)).coerceAtLeast(0L)
        }

    fun reading(pkg: String, from: Long, to: Long): Long? =
        recorded(pkg, from, to).takeIf { it > 0L }

    fun totals(from: Long, to: Long): Map<String, Long> =
        intervals.keys.mapNotNull { pkg -> reading(pkg, from, to)?.let { pkg to it } }.toMap()
}
