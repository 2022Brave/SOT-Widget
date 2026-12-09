package com.personal.sotwidget

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Inclusive local calendar dates. End is exclusive, and today is clipped to now. */
data class AnalyticsRange(val first: LocalDate, val last: LocalDate) {
    init { require(!last.isBefore(first) && last.toEpochDay() - first.toEpochDay() < 30) }
    val count: Int get() = (last.toEpochDay() - first.toEpochDay() + 1).toInt()
    fun start(zone: ZoneId = ZoneId.systemDefault()) = first.atStartOfDay(zone).toInstant().toEpochMilli()
    fun end(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        minOf(now, last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    fun previous() = AnalyticsRange(first.minusDays(count.toLong()), first.minusDays(1))
    fun caption(): String {
        val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
        return if (first == last) first.format(fmt) else first.format(fmt) + " – " + last.format(fmt)
    }
    companion object {
        fun recent(days: Int, today: LocalDate = LocalDate.now()) =
            AnalyticsRange(today.minusDays(days.coerceIn(1, 30).toLong() - 1), today)
        fun yesterday(today: LocalDate = LocalDate.now()) = AnalyticsRange(today.minusDays(1), today.minusDays(1))
    }
}

data class AnalyticsBucket(val label: String, val start: Long, val end: Long)
data class UsageSlice(val bucket: AnalyticsBucket, val millis: Long?)
data class UsageSummary(val screen: List<UsageSlice>, val apps: List<AppSot>, val eventCount: Int)
object RangeAnalytics {
    fun buckets(range: AnalyticsRange, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<AnalyticsBucket> {
        val end = range.end(now, zone)
        if (range.count == 1) {
            val result = mutableListOf<AnalyticsBucket>()
            var time = range.first.atStartOfDay(zone)
            val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
            while (time.toInstant().toEpochMilli() < end) {
                val next = time.plusHours(1)
                result.add(AnalyticsBucket(time.format(fmt), time.toInstant().toEpochMilli(), minOf(end, next.toInstant().toEpochMilli())))
                time = next
            }
            return result
        }
        val fmt = DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault())
        return (0 until range.count).mapNotNull { i ->
            val day = range.first.plusDays(i.toLong())
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val stop = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), end)
            if (stop <= start) null else AnalyticsBucket(day.format(fmt), start, stop)
        }
    }

    internal fun overlap(start: Long, end: Long, from: Long, to: Long) =
        (minOf(end, to) - maxOf(start, from)).coerceAtLeast(0L)

    fun usage(context: Context, range: AnalyticsRange): UsageSummary {
        val now = System.currentTimeMillis()
        val buckets = buckets(range, now)
        if (buckets.isEmpty() || !SotCalculator.hasUsageAccess(context)) return UsageSummary(emptyList(), emptyList(), 0)
        val start = buckets.first().start
        val end = buckets.last().end
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stream = manager.queryEvents((start - 12L * 3_600_000L).coerceAtLeast(0L), end)
        val event = UsageEvents.Event()
        val totals = LongArray(buckets.size)
        val observed = BooleanArray(buckets.size)
        val apps = mutableMapOf<String, Long>()
        val active = mutableMapOf<String, Pair<Long, MutableSet<String>>>()
        var interactive: Boolean? = null
        var screenStart = 0L
        var count = 0
        fun screenUntil(t: Long) {
            val state = interactive ?: return
            buckets.forEachIndexed { i, b ->
                val n = overlap(screenStart, t, b.start, b.end)
                if (n > 0L) {
                    observed[i] = true
                    if (state) totals[i] += n
                }
            }
        }
        fun finishApp(pkg: String, time: Long) {
            val previous = active.remove(pkg) ?: return
            val ms = overlap(previous.first, time, start, end)
            if (ms > 0L) apps[pkg] = (apps[pkg] ?: 0L) + ms
        }
        while (stream != null && stream.hasNextEvent()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            stream.getNextEvent(event)
            val t = event.timeStamp.coerceAtMost(end)
            if (t >= start) count++
            val pkg = event.packageName ?: ""
            val cls = event.className ?: ""
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE, UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    screenUntil(t)
                    interactive = event.eventType == UsageEvents.Event.SCREEN_INTERACTIVE
                    screenStart = t
                }
                UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> {
                    screenUntil(t); interactive = null
                    active.keys.toList().forEach { finishApp(it, t) }
                }
                UsageEvents.Event.ACTIVITY_RESUMED -> if (pkg.isNotEmpty() && pkg != context.packageName) {
                    val existing = active[pkg]
                    if (existing == null) active[pkg] = t to mutableSetOf(cls) else existing.second.add(cls)
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val existing = active[pkg]
                    if (existing != null) {
                        existing.second.remove(cls)
                        if (existing.second.isEmpty()) finishApp(pkg, t)
                    }
                }
            }
        }
        // A range without any events is not evidence of a zero-usage day.
        if (count > 0) {
            screenUntil(end)
            active.keys.toList().forEach { finishApp(it, end) }
        }
        val rows = apps.entries.sortedByDescending { it.value }.map { (pkg, ms) ->
            val name = runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            AppSot(name, pkg, ms)
        }
        return UsageSummary(buckets.mapIndexed { i, b -> UsageSlice(b, if (observed[i] && count > 0) totals[i] else null) }, rows, count)
    }

    fun appUsageBetween(context: Context, pkg: String, start: Long, end: Long): Long? {
        if (!SotCalculator.hasUsageAccess(context) || end <= start) return null
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stream = manager.queryEvents((start - 12L * 3_600_000L).coerceAtLeast(0L), end)
        val event = UsageEvents.Event()
        val active = mutableSetOf<String>()
        var since = 0L
        var total = 0L
        var seen = false
        while (stream != null && stream.hasNextEvent()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            stream.getNextEvent(event)
            if (event.timeStamp >= start) seen = true
            if (event.eventType == UsageEvents.Event.DEVICE_SHUTDOWN || event.eventType == UsageEvents.Event.DEVICE_STARTUP) {
                if (active.isNotEmpty()) total += overlap(since, event.timeStamp, start, end)
                active.clear()
            }
            if (event.packageName != pkg) continue
            val cls = event.className ?: ""
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> { if (active.isEmpty()) since = event.timeStamp; active.add(cls) }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (active.remove(cls) && active.isEmpty()) total += overlap(since, event.timeStamp, start, end)
                }
            }
        }
        if (!seen) return null
        if (active.isNotEmpty()) total += overlap(since, end, start, end)
        return total
    }

    fun category(context: Context, pkg: String): String {
        val c = runCatching { context.packageManager.getApplicationInfo(pkg, 0).category }.getOrDefault(-1)
        return when (c) {
            ApplicationInfo.CATEGORY_GAME -> "Games"
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> "Media"
            ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
            ApplicationInfo.CATEGORY_NEWS -> "News"
            ApplicationInfo.CATEGORY_MAPS -> "Navigation"
            else -> "Other"
        }
    }
}
