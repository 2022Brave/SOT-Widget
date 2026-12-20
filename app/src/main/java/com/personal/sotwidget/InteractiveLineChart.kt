package com.personal.sotwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity

/** A selectable line chart; missing observations break the line, never interpolate. */
class InteractiveLineChart(context: Context, private val points: List<TrendPoint>,
    private val colors: SotTheme.Colors, private val accent: Int, fixedMaximum: Float? = null,
    private val connectPoints: Boolean = true) : LinearLayout(context) {
    private val finite = points.mapNotNull { it.value?.takeIf { v -> v.isFinite() } }
    private val minimum = if (fixedMaximum == null) minOf(0f, finite.minOrNull() ?: 0f) else 0f
    private val maximum = (fixedMaximum ?: finite.maxOrNull() ?: 1f).coerceAtLeast(minimum + 1f)
    private var reveal = 1f
    private var revealAnimator: android.animation.ValueAnimator? = null
    private var entered = false
    private var selected = points.indexOfLast { it.value != null }.coerceAtLeast(0)
    private val label = TextView(context).apply { textSize = 23f; setTextColor(accent) }
    private val detail = TextView(context).apply { textSize = 12f; setTextColor(colors.secondary) }
    private val plot = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var scrubbing = false
        private var vertical = false
        private fun indexAt(x: Float): Int {
            val pad = 12 * resources.displayMetrics.density
            val fraction = ((x - pad) / (width - pad * 2).coerceAtLeast(1f)).coerceIn(0f, 1f)
            return kotlin.math.round(fraction * (points.size - 1).coerceAtLeast(0)).toInt()
        }
        private fun scrub(x: Float) {
            val index = indexAt(x)
            if (index != selected && index in points.indices) {
                select(index)
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pad = 12 * resources.displayMetrics.density
            val w = (width - 2 * pad).coerceAtLeast(1f)
            val h = (height - 2 * pad).coerceAtLeast(1f)
            fun x(i: Int) = pad + w * i / (points.size - 1).coerceAtLeast(1)
            fun y(v: Float) = pad + h * (1 - ((v - minimum) / (maximum - minimum)).coerceIn(0f, 1f))
            paint.color = colors.border; paint.strokeWidth = 1f
            for (i in 0..4) canvas.drawLine(pad, pad + h * i / 4, pad + w, pad + h * i / 4, paint)
            canvas.save()
            canvas.clipRect(0f, 0f, pad + w * reveal + pad * reveal, height.toFloat())
            paint.color = accent; paint.strokeWidth = 3 * resources.displayMetrics.density; paint.strokeCap = Paint.Cap.ROUND
            if (connectPoints) for (i in 1 until points.size) {
                val a = points[i - 1].value; val b = points[i].value
                if (a != null && b != null && a.isFinite() && b.isFinite()) canvas.drawLine(x(i - 1), y(a), x(i), y(b), paint)
            }
            points.forEachIndexed { i, p -> p.value?.takeIf { it.isFinite() }?.let { canvas.drawCircle(x(i), y(it), if (i == selected) 5 * resources.displayMetrics.density else (if (connectPoints) 2f else 3.5f) * resources.displayMetrics.density, paint) } }
            canvas.restore()
            if (selected in points.indices) {
                paint.color = colors.secondary; paint.strokeWidth = resources.displayMetrics.density
                canvas.drawLine(x(selected), pad, x(selected), pad + h, paint)
                points[selected].value?.takeIf { it.isFinite() }?.let {
                    paint.color = accent
                    canvas.drawCircle(x(selected), y(it), 5 * resources.displayMetrics.density, paint)
                }
            }
        }
        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            if (points.isEmpty()) return false
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX=event.x; downY=event.y; scrubbing=false; vertical=false
                    return true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx=kotlin.math.abs(event.x-downX); val dy=kotlin.math.abs(event.y-downY)
                    if (!scrubbing && !vertical && maxOf(dx,dy)>slop) {
                        if (dx>dy) { scrubbing=true; parent.requestDisallowInterceptTouchEvent(true) }
                        else vertical=true
                    }
                    if (scrubbing) scrub(event.x)
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (!vertical) { scrub(event.x); if(!scrubbing) performClick() }
                    parent.requestDisallowInterceptTouchEvent(false)
                    scrubbing=false; vertical=false
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    parent.requestDisallowInterceptTouchEvent(false)
                    scrubbing=false; vertical=false
                }
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }
    init {
        orientation = VERTICAL
        addView(label); addView(detail)
        plot.contentDescription = (if (connectPoints) "Recorded history line chart." else "Recorded observations, shown as separate points.") +
            " Drag horizontally or use previous and next buttons to inspect observations."
        addView(plot, LayoutParams(-1, (140 * resources.displayMetrics.density).toInt()))
        val buttons = LinearLayout(context).apply { orientation = HORIZONTAL }
        for ((name, offset) in listOf("‹ Previous" to -1, "Next ›" to 1)) {
            buttons.addView(TextView(context).apply {
                text = name; gravity = Gravity.CENTER; textSize = 14f; setTextColor(accent)
                minHeight = (44 * resources.displayMetrics.density).toInt()
                isFocusable = true; isClickable = true; setOnClickListener { select(selected + offset) }
            }, LayoutParams(0, -2, 1f))
        }
        addView(buttons)
        select(selected)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (entered) return
        entered = true
        if (!MotionPolicy.enabled(context)) return
        revealAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 550L; interpolator = MotionPolicy.easing
            addUpdateListener { reveal = it.animatedValue as Float; plot.invalidate() }
            start()
        }
    }
    override fun onDetachedFromWindow() {
        revealAnimator?.cancel(); revealAnimator = null; reveal = 1f
        MotionPolicy.reset(label)
        super.onDetachedFromWindow()
    }
    fun select(index: Int) {
        if (index !in points.indices) return
        val changed = selected != index
        selected = index
        label.text = points[index].formatted
        detail.text = points[index].label + " · " + points[index].detail
        if (changed) MotionPolicy.metricChange(label)
        plot.invalidate()
    }
}
