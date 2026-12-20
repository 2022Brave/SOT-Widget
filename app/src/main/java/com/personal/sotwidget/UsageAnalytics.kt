package com.personal.sotwidget

import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailySot(val label: String, val millis: Long?, val complete: Boolean = true) {
    val display: String get() = millis?.let { SotCalculator.formattedTime(it) } ?: "No records"
}
data class AppSot(val name: String, val packageName: String, val millis: Long)

object UsageAnalytics {
    fun weekly(context: Context): List<DailySot> {
        if (!SotCalculator.hasUsageAccess(context)) return emptyList()
        val now = System.currentTimeMillis()
        val days = (0 until 7).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, offset - 6)
            }
            cal.timeInMillis
        }
        val timeline = SotCalculator.timeline(context, days.first(), now, now, now - SystemClock.elapsedRealtime())
        val format = SimpleDateFormat("EEE", Locale.getDefault())
        return days.indices.map { i ->
            val reading = timeline.reading(days[i], if (i == 6) now else days[i + 1])
            DailySot(format.format(Date(days[i])), reading.millis, reading.complete)
        }
    }

    fun topApps(context: Context, limit: Int = 10): List<AppSot> {
        if (!SotCalculator.hasUsageAccess(context)) return emptyList()
        val end = System.currentTimeMillis()
        val start = Calendar.getInstance().apply { timeInMillis = end; add(Calendar.DAY_OF_YEAR, -7) }.timeInMillis
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val grouped = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
            .filter { it.packageName != context.packageName && it.totalTimeInForeground > 0L }
            .groupBy { it.packageName }
            .mapValues { entry -> entry.value.sumOf { it.totalTimeInForeground } }
        return grouped.entries.sortedByDescending { it.value }.take(limit).map { entry ->
            val label = try {
                val info = context.packageManager.getApplicationInfo(entry.key, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) { entry.key }
            AppSot(label, entry.key, entry.value)
        }
    }
    fun dailyAppUsage(context: Context, packageName: String): List<DailySot> {
        if (!SotCalculator.hasUsageAccess(context)) return emptyList()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val formatter = SimpleDateFormat("EEE", Locale.getDefault())
        return (0 until 7).map { offset ->
            val day = (calendar.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset - 6) }
            val start = day.timeInMillis
            val end = minOf((day.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis, now)
            val millis = if (end <= start) null else manager
                .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                ?.filter { it.packageName == packageName }
                ?.sumOf { it.totalTimeInForeground }
            DailySot(formatter.format(Date(start)), millis, false)
        }
    }

}
