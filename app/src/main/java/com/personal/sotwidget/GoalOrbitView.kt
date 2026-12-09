package com.personal.sotwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

class GoalOrbitView(context: Context, private val colors: SotTheme.Colors, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var goal: Float? = null
    private var shown = 0f
    private var animator: ValueAnimator? = null
    fun setGoal(value: Float?) {
        val next = value?.coerceIn(0f, 1f)?.let { kotlin.math.round(it * 100f) / 100f }
        if (next == goal) return
        goal = next
        animator?.cancel()
        val end = next ?: 0f
        contentDescription = if (next == null) "Daily goal unavailable" else "Daily goal ${(next * 100).toInt()} percent"
        if (!MotionPolicy.enabled(context) || next == null) { shown = end; invalidate(); return }
        animator = ValueAnimator.ofFloat(shown, end).apply {
            duration = 420L; interpolator = MotionPolicy.easing
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start()
        }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val size = minOf(width, height).toFloat()
        val inset = 7 * density
        val box = RectF((width-size)/2+inset, (height-size)/2+inset, (width+size)/2-inset, (height+size)/2-inset)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 7 * density; paint.strokeCap = Paint.Cap.ROUND
        paint.color = colors.border
        canvas.drawOval(box, paint)
        if (shown > 0f) { paint.color = accent; canvas.drawArc(box, -90f, shown*360f, false, paint) }
        paint.style = Paint.Style.FILL; paint.color = colors.primary; paint.textAlign = Paint.Align.CENTER
        paint.textSize = 16 * resources.displayMetrics.scaledDensity
        val label = goal?.let { "${(it*100).toInt()}%" } ?: "—"
        canvas.drawText(label, width/2f, height/2f-(paint.ascent()+paint.descent())/2, paint)
    }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; shown = goal ?: 0f; super.onDetachedFromWindow() }
}
