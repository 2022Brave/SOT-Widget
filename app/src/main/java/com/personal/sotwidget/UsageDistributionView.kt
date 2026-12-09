package com.personal.sotwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import java.util.Locale

/** Distribution of recorded foreground app time, not a fraction of device screen time. */
class UsageDistributionView(context: Context, apps: List<AppSot>, colors: SotTheme.Colors, accent: Int) : LinearLayout(context) {
    private var reveal = 1f
    private var animator: android.animation.ValueAnimator? = null
    private var entered = false
    private lateinit var ringView: View
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val total = apps.sumOf { it.millis }.coerceAtLeast(1L)
        val slices = apps.take(4).map { it.name to it.millis }.toMutableList()
        val rest = apps.drop(4).sumOf { it.millis }
        if (rest > 0) slices.add("Other apps" to rest)
        val palette = listOf(accent, 0xFFA78BFA.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(), colors.secondary)
        val chart = object : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                val stroke = 12 * resources.displayMetrics.density
                val margin = stroke / 2 + 3 * resources.displayMetrics.density
                val box = RectF(margin, margin, width - margin, height - margin)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke
                var start = -90f
                slices.forEachIndexed { i, item ->
                    val sweep = item.second.toDouble().div(total).times(360).toFloat()
                    paint.color = palette[i]
                    val visible = minOf(sweep, (360f * reveal - (start + 90f)).coerceAtLeast(0f))
                    if (visible > 0f) canvas.drawArc(box, start, visible, false, paint)
                    start += sweep
                }
                paint.style = Paint.Style.FILL; paint.color = colors.primary
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 12 * resources.displayMetrics.scaledDensity
                canvas.drawText("Usage", width / 2f, height / 2f - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        ringView = chart
        chart.contentDescription = "Foreground app time distribution. Shares are listed beside the chart."
        val size = (104 * resources.displayMetrics.density).toInt()
        addView(chart, LayoutParams(size, size))
        val legend = LinearLayout(context).apply { orientation = VERTICAL; setPadding((12 * resources.displayMetrics.density).toInt(), 0, 0, 0) }
        slices.forEachIndexed { i, item ->
            legend.addView(TextView(context).apply {
                text = "● " + item.first + " · " + String.format(Locale.US, "%.0f%%", item.second * 100.0 / total)
                textSize = 12f; setTextColor(colors.primary)
                val span = android.text.SpannableString(text)
                span.setSpan(android.text.style.ForegroundColorSpan(palette[i]), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text = span
                maxLines = 2
            })
        }
        addView(legend, LayoutParams(0, -2, 1f))
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (entered) return
        entered = true
        if (!MotionPolicy.enabled(context)) return
        animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 600L; interpolator = MotionPolicy.easing
            addUpdateListener { reveal = it.animatedValue as Float; ringView.invalidate() }
            start()
        }
    }
    override fun onDetachedFromWindow() {
        animator?.cancel(); animator = null; reveal = 1f
        super.onDetachedFromWindow()
    }
}
