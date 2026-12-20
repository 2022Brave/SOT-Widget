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
data class UsageSlice(val bucket: AnalyticsBucket, val millis: Long?, val complete: Boolean = false)
data class UsageSummary(val screen: List<UsageSlice>, val apps: List<AppSot>, val eventCount: Int, val selectedApp: List<UsageSlice> = emptyList())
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

    fun usage(context: Context, range: AnalyticsRange, selectedPackage: String? = null): UsageSummary {
        val now = System.currentTimeMillis()
        val buckets = buckets(range, now)
        if (buckets.isEmpty() || !SotCalculator.hasUsageAccess(context)) return UsageSummary(emptyList(), emptyList(), 0)
        val start = buckets.first().start
        val end = buckets.last().end
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val queryEnd = minOf(now, end + SotCalculator.SESSION_LOOKBACK)
        val stream = try { manager.queryEvents((start - SotCalculator.SESSION_LOOKBACK).coerceAtLeast(0L), queryEnd) }
            catch (_: SecurityException) { null } catch (_: IllegalStateException) { null }
        val bootAt = now - android.os.SystemClock.elapsedRealtime()
        val screen = ScreenTimeline(bootAt)
        val event = UsageEvents.Event()
        val selectedTotals = LongArray(buckets.size)
        val eventObserved = BooleanArray(buckets.size)
        val apps = mutableMapOf<String, Long>()
        val active = mutableMapOf<String, Pair<Long, MutableSet<String>>>()
        var count = 0
        fun finishApp(pkg: String, time: Long) {
            val previous = active.remove(pkg) ?: return
            val ms = overlap(previous.first, time, start, end)
            if (ms > 0L) apps[pkg] = (apps[pkg] ?: 0L) + ms
            if (pkg == selectedPackage) buckets.forEachIndexed { i, bucket ->
                selectedTotals[i] += overlap(previous.first, time, bucket.start, bucket.end)
            }
        }
        while (stream != null && stream.hasNextEvent()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            if (!stream.getNextEvent(event)) break
            val t = event.timeStamp
            if (t > queryEnd) continue
            screen.event(t, event.eventType)
            if (t >= end) continue
            if (t >= start) {
                count++
                if (selectedPackage != null) buckets.indexOfFirst { t >= it.start && t < it.end }.takeIf { it >= 0 }?.let { eventObserved[it] = true }
            }
            val pkg = event.packageName ?: ""
            val cls = event.className ?: ""
            when (event.eventType) {
                UsageEvents.Event.DEVICE_STARTUP -> active.clear()
                UsageEvents.Event.DEVICE_SHUTDOWN -> active.keys.toList().forEach { finishApp(it, t) }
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
        // A historical open screen interval needs a later explicit event; only
        // the actual present can use a matching PowerManager state to close a tail.
        if (queryEnd == now && stream != null) {
            val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            screen.finishLive(now, power.isInteractive, bootAt)
        }
        if (count > 0) active.keys.toList().forEach { finishApp(it, end) }
        val rows = apps.entries.sortedByDescending { it.value }.map { (pkg, ms) ->
            val name = runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            AppSot(name, pkg, ms)
        }
        return UsageSummary(buckets.map { b -> screen.reading(b.start, b.end).let { UsageSlice(b, it.millis, it.complete) } }, rows, count,
            if (selectedPackage == null) emptyList() else buckets.mapIndexed { i, b ->
                UsageSlice(b, selectedTotals[i].takeIf { it > 0 || eventObserved[i] })
            })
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
