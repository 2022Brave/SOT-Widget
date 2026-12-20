package com.personal.sotwidget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Null means a missing observation, not a recorded zero. Values are display-only. */
data class TrendPoint(val label: String, val value: Float?, val formatted: String, val detail: String)

class InteractiveTrendView(
    context: Context,
    private val points: List<TrendPoint>,
    private val colors: SotTheme.Colors,
    private val accent: Int,
    fixedMaximum: Float? = null
) : LinearLayout(context) {
    private val maximum = (fixedMaximum ?: points.mapNotNull { it.value?.takeIf { value -> value.isFinite() } }.maxOrNull() ?: 0f)
        .takeIf { it.isFinite() && it > 0f } ?: 1f
    private val valueLabel = label("", 24f, accent, true)
    private val detailLabel = label("", 12f, colors.secondary, false)
    private val columns = mutableListOf<LinearLayout>()
    private val fills = mutableListOf<View>()
    private val captions = mutableListOf<TextView>()
    private var entered = false

    var selectedIndex: Int = -1
        private set

    init {
        orientation = VERTICAL
        addView(valueLabel)
        addView(detailLabel)
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        if (points.size > 8) {
            val scroll = android.widget.HorizontalScrollView(context).apply {
                isFillViewport = true
                isHorizontalScrollBarEnabled = true
                addView(row, android.widget.FrameLayout.LayoutParams(-2, -2))
            }
            addView(scroll, LayoutParams(-1, -2).apply { topMargin = dp(12) })
        } else addView(row, LayoutParams(-1, -2).apply { topMargin = dp(12) })
        points.forEachIndexed { index, point ->
            val missing = point.value?.isFinite() != true
            val column = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumWidth = 0
                setPadding(dp(2), dp(4), dp(2), dp(5))
                isFocusable = true
                isClickable = true
                contentDescription = point.label + ", " + point.formatted + ", " + point.detail
                setOnClickListener { select(index) }
            }
            val track = FrameLayout(context).apply {
                background = if (missing) surface(android.graphics.Color.TRANSPARENT, 8).apply {
                    setStroke(dp(1), this@InteractiveTrendView.colors.secondary, dp(4).toFloat(), dp(3).toFloat())
                } else surface(colors.border, 8)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val ratio = fraction(point.value)
            val bar = View(context).apply {
                background = surface(accent, 8)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // A missing observation or actual zero has no filled bar.
                visibility = if (ratio > 0f) View.VISIBLE else View.INVISIBLE
            }
            track.addView(bar, FrameLayout.LayoutParams(-1, (dp(100) * ratio).roundToInt().coerceAtLeast(1), Gravity.BOTTOM))
            column.addView(track, LayoutParams(-1, dp(100)).apply { marginStart = dp(4); marginEnd = dp(4) })
            val caption = label(point.label, 10f, colors.secondary, true).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            column.addView(caption, LayoutParams(-1, -2).apply { topMargin = dp(7) })
            row.addView(column, if (points.size > 8) LayoutParams(dp(48), -2) else LayoutParams(0, -2, 1f))
            columns.add(column)
            fills.add(bar)
            captions.add(caption)
        }
        if (points.any { it.value?.isFinite() != true }) addView(label("Dashed bars · no records", 11f, colors.secondary, false),
            LayoutParams(-1, -2).apply { topMargin = dp(5) })
        val initial = points.indexOfLast { it.value?.isFinite() == true }.takeIf { it >= 0 } ?: points.lastIndex
        if (initial >= 0) select(initial)
    }

    internal fun fraction(value: Float?): Float =
        if (value == null || !value.isFinite()) 0f else (value / maximum).coerceIn(0f, 1f)

    fun select(index: Int) {
        if (index !in points.indices) return
        val changed = selectedIndex >= 0 && selectedIndex != index
        selectedIndex = index
        val point = points[index]
        valueLabel.text = point.formatted
        detailLabel.text = point.label + " · " + point.detail
        if (changed) MotionPolicy.metricChange(valueLabel)
        for (i in columns.indices) {
            val active = i == index
            columns[i].isSelected = active
            columns[i].background = RippleDrawable(ColorStateList.valueOf(0x22888888),
                surface(if (active) colors.border else android.graphics.Color.TRANSPARENT, 10), surface(android.graphics.Color.WHITE, 10))
            captions[i].setTextColor(if (active) colors.primary else colors.secondary)
            fills[i].alpha = if (active) 1f else 0.65f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (entered) return
        entered = true
        if (!MotionPolicy.enabled(context)) return
        fills.forEachIndexed { index, bar ->
            if (bar.visibility != View.VISIBLE) return@forEachIndexed
            bar.pivotY = bar.layoutParams.height.toFloat()
            bar.scaleY = 0f
            bar.animate().scaleY(1f).setStartDelay(minOf(index, 8) * 30L).setDuration(420L)
                .setInterpolator(MotionPolicy.springEase).start()
        }
    }

    override fun onDetachedFromWindow() {
        fills.forEach { it.animate().cancel(); it.scaleY = 1f }
        MotionPolicy.reset(valueLabel)
        super.onDetachedFromWindow()
    }

    private fun surface(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
