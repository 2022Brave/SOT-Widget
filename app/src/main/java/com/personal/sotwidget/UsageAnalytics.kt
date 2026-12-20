package com.personal.sotwidget

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DailySot(val label: String, val millis: Long?, val complete: Boolean = true, val date: LocalDate? = null) {
    val display: String get() = millis?.let { SotCalculator.formattedTime(it) } ?: "No records"
}
data class AppSot(val name: String, val packageName: String, val millis: Long)
data class WeeklyUsage(val screen: List<DailySot>, val apps: List<AppSot>)

object UsageAnalytics {
    /** Same seven local calendar dates and evidence rules for card, app and CSV. */
    fun weeklySummary(context: Context, appLimit: Int = 50): WeeklyUsage {
        if (!SotCalculator.hasUsageAccess(context)) return WeeklyUsage(emptyList(), emptyList())
        val today = LocalDate.now()
        val range = AnalyticsRange.recent(7, today)
        val usage = RangeAnalytics.usage(context, range, maxApps = appLimit)
        return WeeklyUsage(asWeek(today, usage.screen), usage.apps)
    }

    fun weekly(context: Context): List<DailySot> = weeklySummary(context, 0).screen

    fun topApps(context: Context, limit: Int = 10): List<AppSot> =
        weeklySummary(context, limit).apps

    fun dailyAppUsage(context: Context, packageName: String): List<DailySot> {
        if (!SotCalculator.hasUsageAccess(context)) return emptyList()
        val today = LocalDate.now()
        val usage = RangeAnalytics.usage(context, AnalyticsRange.recent(7, today), packageName, maxApps = 0)
        return asWeek(today, usage.selectedApp)
    }

    internal fun asWeek(today: LocalDate, slices: List<UsageSlice>, zone: ZoneId = ZoneId.systemDefault()): List<DailySot> {
        val byStart = slices.associateBy { it.bucket.start }
        val format = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
        return (0 until 7).map { offset ->
            val date = today.minusDays((6 - offset).toLong())
            val slice = byStart[date.atStartOfDay(zone).toInstant().toEpochMilli()]
            DailySot(date.format(format), slice?.millis, slice?.complete ?: false, date)
        }
    }
}
