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
            WidgetPreferences.SINCE_FULL_CHARGE -> {
                val recorded = WidgetPreferences.lastFullCharge(context)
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

    fun modeLabel(mode: Int): String = when (mode) {
        WidgetPreferences.SINCE_RESTART -> "SINCE RESTART"
        WidgetPreferences.SINCE_FULL_CHARGE -> "SINCE FULL CHARGE"
        else -> "TODAY • SINCE MIDNIGHT"
    }

    fun formattedTime(milliseconds: Long): String {
        val totalMinutes = milliseconds / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return "${hours}h ${minutes}m"
    }
}
