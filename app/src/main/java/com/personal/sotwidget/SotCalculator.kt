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
    private const val SESSION_LOOKBACK = 12L * 60L * 60L * 1000L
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
    fun currentMillis(context: Context, mode: Int = WidgetPreferences.trackingMode(context)): Long {
        if (!hasUsageAccess(context)) return 0L
        val now = System.currentTimeMillis()
        val start = when (mode) {
            WidgetPreferences.SINCE_RESTART -> now - SystemClock.elapsedRealtime()
            WidgetPreferences.SINCE_FULL_CHARGE -> WidgetPreferences.lastFullCharge(context).takeIf { it > 0L } ?: return 0L
            else -> midnight(now)
        }
        return calculateBetween(context, start, now)
    }
    fun todayMillis(context: Context) = currentMillis(context, WidgetPreferences.SINCE_MIDNIGHT)
    private fun midnight(now: Long) = Calendar.getInstance().apply {
        timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    private fun calculateBetween(context: Context, start: Long, now: Long): Long {
        if (start >= now) return 0L
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents((start - SESSION_LOOKBACK).coerceAtLeast(0L), now)
        val event = UsageEvents.Event()
        var interactive = false; var since = 0L; var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> if (!interactive) { interactive = true; since = event.timeStamp }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> if (interactive) {
                    val clipped = maxOf(since, start)
                    if (event.timeStamp > clipped) total += event.timeStamp - clipped
                    interactive = false; since = 0L
                }
            }
        }
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (interactive && power.isInteractive) {
            val clipped = maxOf(since, start)
            if (now > clipped) total += now - clipped
        }
        return total.coerceAtLeast(0L)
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
