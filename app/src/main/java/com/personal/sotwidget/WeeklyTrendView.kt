package com.personal.sotwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.graphics.Color

/** Lightweight seven-day SOT chart. It draws only when data changes. */
class WeeklyTrendView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val bars = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labels = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        color = Color.rgb(145, 158, 174)
        textAlign = Paint.Align.CENTER
    }
    private var data: List<SotCalculator.DailySot> = emptyList()
    private var accent = Color.rgb(0, 217, 245)
    private var hasAccess = false
    private val radius = 7f * density

    fun setData(value: List<SotCalculator.DailySot>, accentColor: Int, access: Boolean) {
        data = value
        accent = accentColor
        hasAccess = access
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = 8f * density
        val right = width - 8f * density
        val top = 12f * density
        val labelHeight = 24f * density
        val chartBottom = height - labelHeight
        val chartHeight = (chartBottom - top).coerceAtLeast(1f)
        if (!hasAccess || data.isEmpty()) {
            labels.textAlign = Paint.Align.LEFT
            canvas.drawText("Grant Usage Access to build your weekly trend.", left, top + 22f * density, labels)
            return
        }
        val maxValue = (data.maxOfOrNull { it.totalMillis } ?: 0L).coerceAtLeast(60_000L)
        val slot = (right - left) / data.size
        val barWidth = minOf(22f * density, slot * 0.48f)
        data.forEachIndexed { index, item ->
            val centerX = left + slot * (index + 0.5f)
            val barHeight = (item.totalMillis.toFloat() / maxValue).coerceIn(0f, 1f) * chartHeight
            bars.color = Color.argb(35, 150, 165, 180)
            canvas.drawRoundRect(
                RectF(centerX - barWidth / 2f, chartBottom - chartHeight, centerX + barWidth / 2f, chartBottom),
                radius, radius, bars
            )
            if (barHeight > 0f) {
                bars.color = if (index == data.lastIndex) accent else Color.argb(155,
                    Color.red(accent), Color.green(accent), Color.blue(accent))
                canvas.drawRoundRect(
                    RectF(centerX - barWidth / 2f, chartBottom - barHeight, centerX + barWidth / 2f, chartBottom),
                    radius, radius, bars
                )
            }
            labels.textAlign = Paint.Align.CENTER
            canvas.drawText(item.label, centerX, height - 5f * density, labels)
        }
    }
}
