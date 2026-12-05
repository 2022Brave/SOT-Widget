package com.personal.sotwidget

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import java.util.Calendar

object SotCalculator {
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun todayMillis(context: Context): Long {
        if (!hasUsageAccess(context)) return 0L

        val now = System.currentTimeMillis()
        val midnightCalendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val midnight = midnightCalendar.timeInMillis
        val lookbackStart = midnight - 12L * 60L * 60L * 1000L

        val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usageManager.queryEvents(lookbackStart, now)
        val event = UsageEvents.Event()

        var isInteractive = false
        var interactiveSince = 0L
        var total = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val timestamp = event.timeStamp
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    if (!isInteractive) {
                        isInteractive = true
                        interactiveSince = timestamp
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    if (isInteractive) {
                        val clippedStart = maxOf(interactiveSince, midnight)
                        if (timestamp > clippedStart) total += timestamp - clippedStart
                        isInteractive = false
                        interactiveSince = 0L
                    }
                }
            }
        }

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (isInteractive && powerManager.isInteractive) {
            val clippedStart = maxOf(interactiveSince, midnight)
            if (now > clippedStart) total += now - clippedStart
        }

        return total.coerceAtLeast(0L)
    }

    fun formattedTime(milliseconds: Long): String {
        val totalMinutes = milliseconds / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return "${hours}h ${minutes}m"
    }
}
