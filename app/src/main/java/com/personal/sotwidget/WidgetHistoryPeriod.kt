package com.personal.sotwidget

internal object WidgetHistoryPeriod {
    private val choices = listOf(1,7,30)
    fun normalize(days: Int, default: Int = 1): Int = if(days in choices) days else if(default in choices) default else 1
    fun next(days: Int): Int = choices[(choices.indexOf(normalize(days))+1)%choices.size]
    fun label(days: Int): String = if(normalize(days)==1) "24H" else "${normalize(days)}D"
    fun durationMs(days: Int): Long = normalize(days)*86_400_000L
    fun inWindow(timestamp: Long, now: Long, days: Int): Boolean =
        timestamp in (now-durationMs(days))..now
}
