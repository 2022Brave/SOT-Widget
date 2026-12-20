package com.personal.sotwidget

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import java.util.Calendar

object SotCalculator {
    internal const val SESSION_LOOKBACK = 12L * 60L * 60L * 1000L
    fun usageAccessMode(context: Context): Int {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return try {
            if (android.os.Build.VERSION.SDK_INT >= 29) appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
        } catch (_: RuntimeException) { AppOpsManager.MODE_ERRORED }
    }
    fun hasUsageAccess(context: Context) = usageAccessMode(context) == AppOpsManager.MODE_ALLOWED
    internal fun midnight(now: Long) = Calendar.getInstance().apply {
        timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun currentReading(context: Context, mode: Int = WidgetPreferences.trackingMode(context)): ScreenTimeReading =
        readings(context, setOf(mode)).getValue(mode)

    /** Share one event scan across all requested tracking periods. */
    fun readings(context: Context, modes: Set<Int>): Map<Int, ScreenTimeReading> {
        val now = System.currentTimeMillis()
        val bootAt = now - SystemClock.elapsedRealtime()
        val starts = modes.associateWith { mode ->
            when (mode) {
                WidgetPreferences.SINCE_RESTART -> bootAt
                WidgetPreferences.SINCE_FULL_CHARGE -> WidgetPreferences.lastFullCharge(context).takeIf { it > 0L }
                else -> midnight(now)
            }
        }
        val earliest = starts.values.filterNotNull().filter { it < now }.minOrNull()
        val timeline = if (earliest != null) timeline(context, earliest, now, now, bootAt) else ScreenTimeline()
        return starts.mapValues { (_, start) ->
            if (start == null) ScreenTimeReading() else timeline.reading(start, now)
        }
    }

    /** The query end may extend beyond a historical requested range to close its last interval. */
    internal fun timeline(context: Context, start: Long, queryEnd: Long, now: Long, bootAt: Long): ScreenTimeline {
        val result = ScreenTimeline(bootAt)
        if (queryEnd <= start || !hasUsageAccess(context)) return result
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stream = try {
            manager.queryEvents((start - SESSION_LOOKBACK).coerceAtLeast(0L), queryEnd)
        } catch (_: SecurityException) { null } catch (_: IllegalStateException) { null }
        // Android can return null before the user unlocks after boot.
        val event = UsageEvents.Event()
        while (stream != null && stream.hasNextEvent()) {
            if (!stream.getNextEvent(event)) break
            if (event.timeStamp <= queryEnd) result.event(event.timeStamp, event.eventType)
        }
        if (queryEnd == now && stream != null) {
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            result.finishLive(now, power.isInteractive, bootAt)
        }
        return result
    }

    fun modeLabel(mode: Int) = when (mode) {
        WidgetPreferences.SINCE_RESTART -> "SINCE RESTART"
        WidgetPreferences.SINCE_FULL_CHARGE -> "SINCE LAST CHARGE"
        else -> "TODAY • SINCE MIDNIGHT"
    }
    fun formattedTime(ms: Long): String {
        val minutes = ms / 60_000L
        return (minutes / 60L).toString() + "h " + (minutes % 60L) + "m"
    }
}
