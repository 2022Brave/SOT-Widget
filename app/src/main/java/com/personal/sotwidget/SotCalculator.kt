package com.personal.sotwidget

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale

object SotCalculator {
    private const val SESSION_LOOKBACK = 12L * 60L * 60L * 1000L

    /**
     * Returns the system app-op mode for Usage Access. This is a special permission/app-op,
     * not a normal runtime permission shown in the app's runtime-permission list.
     */
    fun usageAccessMode(context: Context): Int {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
        } catch (_: RuntimeException) {
            AppOpsManager.MODE_ERRORED
        }
    }

    fun hasUsageAccess(context: Context): Boolean =
        usageAccessMode(context) == AppOpsManager.MODE_ALLOWED

    fun currentMillis(context: Context, mode: Int = WidgetPreferences.trackingMode(context)): Long {
        if (!hasUsageAccess(context)) return 0L
        val now = System.currentTimeMillis()
        val start = when (mode) {
            WidgetPreferences.SINCE_RESTART -> now - SystemClock.elapsedRealtime()
            WidgetPreferences.SINCE_LAST_CHARGE -> {
                if (WidgetPreferences.isCharging(context)) return 0L
                val recorded = WidgetPreferences.lastCharge(context)
                if (recorded > 0L) recorded else return 0L
            }
            else -> midnight(now)
        }
        return calculateBetween(context, start, now)
    }

    fun todayMillis(context: Context): Long = currentMillis(context, WidgetPreferences.SINCE_MIDNIGHT)

    private fun midnight(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun calculateBetween(context: Context, start: Long, now: Long): Long {
        if (start >= now) return 0L
        val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        // Look back to discover whether the screen session was already active at the selected boundary.
        val queryStart = (start - SESSION_LOOKBACK).coerceAtLeast(0L)
        val events = usageManager.queryEvents(queryStart, now)
        val event = UsageEvents.Event()

        var interactive = false
        var interactiveSince = 0L
        var total = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    if (!interactive) {
                        interactive = true
                        interactiveSince = event.timeStamp
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    if (interactive) {
                        val clippedStart = maxOf(interactiveSince, start)
                        if (event.timeStamp > clippedStart) total += event.timeStamp - clippedStart
                        interactive = false
                        interactiveSince = 0L
                    }
                }
            }
        }

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (interactive && powerManager.isInteractive) {
            val clippedStart = maxOf(interactiveSince, start)
            if (now > clippedStart) total += now - clippedStart
        }
        return total.coerceAtLeast(0L)
    }

    data class AppUsage(val packageName: String, val appName: String, val totalMillis: Long)

    /** Today's foreground duration per app. This is app usage, not total screen-on time. */
    fun todayAppUsage(context: Context, limit: Int = 6): List<AppUsage> {
        if (!hasUsageAccess(context) || limit < 1) return emptyList()
        val now = System.currentTimeMillis()
        val start = midnight(now)
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)
        val packageManager = context.packageManager
        return stats.asSequence()
            .filter { it.totalTimeInForeground > 0L && it.packageName != context.packageName }
            .groupBy { it.packageName }
            .mapNotNull { (packageName, entries) ->
                val duration = entries.sumOf { it.totalTimeInForeground }
                if (duration <= 0L) null else {
                    val label = try {
                        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
                    } catch (_: Exception) { packageName.substringAfterLast('.') }
                    AppUsage(packageName, label, duration)
                }
            }
            .sortedByDescending { it.totalMillis }
            .take(limit)
    }

    data class DailySot(val label: String, val totalMillis: Long)

    /**
     * Reconstructs the last seven local-calendar days from screen interactive events.
     * Each interval is clipped to its day bucket, so midnight and timezone boundaries
     * are handled without treating app foreground time as screen-on time.
     */
    fun weeklyTotals(context: Context, days: Int = 7): List<DailySot> {
        if (!hasUsageAccess(context) || days < 1) return emptyList()
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(days - 1))
        }
        val starts = LongArray(days)
        val ends = LongArray(days)
        for (index in 0 until days) {
            starts[index] = calendar.timeInMillis
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            ends[index] = minOf(calendar.timeInMillis, now)
        }
        val totals = LongArray(days)
        val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usageManager.queryEvents((starts.first() - SESSION_LOOKBACK).coerceAtLeast(0L), now)
        val event = UsageEvents.Event()
        var interactive = false
        var interactiveSince = 0L

        fun addInterval(from: Long, to: Long) {
            if (to <= from) return
            for (index in starts.indices) {
                val clippedFrom = maxOf(from, starts[index])
                val clippedTo = minOf(to, ends[index])
                if (clippedTo > clippedFrom) totals[index] += clippedTo - clippedFrom
            }
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> if (!interactive) {
                    interactive = true
                    interactiveSince = event.timeStamp
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> if (interactive) {
                    addInterval(interactiveSince, event.timeStamp)
                    interactive = false
                    interactiveSince = 0L
                }
            }
        }
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (interactive && powerManager.isInteractive) addInterval(interactiveSince, now)

        val formatter = SimpleDateFormat("EEE", Locale.getDefault())
        return starts.indices.map { index ->
            DailySot(formatter.format(starts[index]), totals[index])
        }
    }

    fun modeLabel(mode: Int): String = when (mode) {
        WidgetPreferences.SINCE_RESTART -> "SINCE RESTART"
        WidgetPreferences.SINCE_FULL_CHARGE -> "SINCE LAST CHARGE"
        else -> "TODAY • SINCE MIDNIGHT"
    }

    fun formattedTime(milliseconds: Long): String {
        val totalMinutes = milliseconds / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return "${hours}h ${minutes}m"
    }
}
