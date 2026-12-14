package com.personal.sotwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.math.sin

/**
 * A native, finite-duration glass morph. Optical shading is simulated inside the view,
 * not a capture of the wallpaper or an expensive live backdrop blur.
 */
class LiquidTimeCapsule(context: Context, private val colors: SotTheme.Colors, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Path()
    private val bounds = RectF()
    private val density = resources.displayMetrics.density
    private val type = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var morph = 0f
    private var light = 0f
    private var roll = 1f
    private var oldValue = ""
    private var value = "—"
    private var period = "TODAY"
    private var morphAnimator: ValueAnimator? = null
    private var lightAnimator: ValueAnimator? = null
    private var rollAnimator: ValueAnimator? = null
    var expanded: Boolean = false
        private set
    var onExpansionChanged: ((Boolean) -> Unit)? = null

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        updateDescription()
    }

    private fun canAnimate() = isAttachedToWindow && isShown && windowVisibility == VISIBLE && MotionPolicy.enabled(context)
    private fun updateDescription() {
        contentDescription = if (expanded) "$period, $value. Tap to collapse timer." else "$period, $value. Tap to expand timer."
    }

    override fun performClick(): Boolean {
        super.performClick()
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        setExpanded(!expanded)
        return true
    }

    fun setExpanded(next: Boolean, animate: Boolean = true) {
        val changed = expanded != next
        expanded = next
        isSelected = next
        updateDescription()
        morphAnimator?.cancel()
        val target = if (next) 1f else 0f
        if (!animate || !canAnimate()) {
            morph = target
            light = 0f
            invalidate()
        } else {
            val from = morph
            morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 640L
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    morph = if (t >= 1f) target else from + (target - from) * spring(t)
                    light = sin(t * Math.PI).toFloat().coerceAtLeast(0f)
                    invalidate()
                }
                start()
            }
        }
        if (changed) onExpansionChanged?.invoke(next)
    }

    fun pulse() {
        if (!canAnimate()) { light = 0f; invalidate(); return }
        lightAnimator?.cancel()
        lightAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520L
            interpolator = MotionPolicy.easing
            addUpdateListener {
                val t = it.animatedValue as Float
                light = sin(t * Math.PI).toFloat().coerceAtLeast(0f)
                invalidate()
            }
            start()
        }
    }

    fun setReading(label: String, reading: String) {
        if (label == period && reading == value) return
        val previous = value
        val samePeriod = period == label
        period = label
        value = reading
        updateDescription()
        rollAnimator?.cancel()
        // Roll only consecutive real readings, including minute/hour carry.
        val rollSeconds = samePeriod && SpringMotion.consecutiveTimer(previous, reading)
        if (expanded && rollSeconds && canAnimate()) {
            oldValue = previous
            roll = 0f
            rollAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L
                interpolator = MotionPolicy.springEase
                addUpdateListener { roll = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { oldValue = reading; roll = 1f; invalidate() }
    }

    fun finishMotion() {
        morphAnimator?.cancel(); morphAnimator = null
        lightAnimator?.cancel(); lightAnimator = null
        rollAnimator?.cancel(); rollAnimator = null
        morph = if (expanded) 1f else 0f
        light = 0f; roll = 1f; oldValue = value
        invalidate()
    }

    override fun onDetachedFromWindow() { finishMotion(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) finishMotion()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val scale = morph.coerceIn(0f, 1f)
        val cx = width / 2f
        val cy = height / 2f
        val small = minOf(64f * density, height * .72f, width * .75f)
        val large = (width - 12f * density).coerceAtLeast(small)
        val w = (small + (large - small) * morph).coerceIn(small * .94f, width - 2f * density)
        val h = small + 7f * density * scale
        val left = cx - w / 2
        val right = cx + w / 2
        val top = cy - h / 2
        val bottom = cy + h / 2
        val radius = h / 2
        val bend = (sin(scale * Math.PI).toFloat() * light * 7f * density)
        bounds.set(left, top, right, bottom)
        // The ends stay rounded while the top and bottom curve stretch elastically.
        outline.reset()
        outline.moveTo(left + radius, top)
        outline.cubicTo(cx - w * .12f, top - bend, cx + w * .12f, top + bend, right - radius, top)
        outline.cubicTo(right - radius * .42f, top, right, cy - radius * .55f, right, cy)
        outline.cubicTo(right, cy + radius * .55f, right - radius * .42f, bottom, right - radius, bottom)
        outline.cubicTo(cx + w * .12f, bottom + bend, cx - w * .12f, bottom - bend, left + radius, bottom)
        outline.cubicTo(left + radius * .42f, bottom, left, cy + radius * .55f, left, cy)
        outline.cubicTo(left, cy - radius * .55f, left + radius * .42f, top, left + radius, top)
        outline.close()

        paint.reset(); paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(left, top, right, bottom,
            intArrayOf(blend(colors.panel, 0xFF546982.toInt(), .42f), blend(colors.panel, 0xFF14243D.toInt(), .50f),
                blend(colors.panel, accent, .23f)), floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(outline, paint)
        canvas.save()
        canvas.clipPath(outline)
        val energy = (.24f + light * .55f).coerceIn(0f, 1f)
        fun glow(x: Float, y: Float, size: Float, color: Int) {
            paint.shader = RadialGradient(x, y, size.coerceAtLeast(1f),
                intArrayOf(alpha(color, energy), alpha(color, energy * .24f), Color.TRANSPARENT),
                floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(left, top - bend, right, bottom + bend, paint)
        }
        glow(left + w * (.26f + .25f * light), bottom + h * .12f, w * .47f, 0xFFE64CA7.toInt())
        glow(right - w * .19f, bottom, w * .36f, 0xFF38BDF8.toInt())
        glow(left + w * .15f, bottom, w * .28f, 0xFFFFA55B.toInt())
        paint.shader = LinearGradient(cx, top, cx, bottom, intArrayOf(0x70FFFFFF, 0x06FFFFFF, 0x00FFFFFF, 0x32FFFFFF),
            floatArrayOf(0f, .16f, .72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(left, top, right, bottom, paint)
        canvas.restore()

        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * density
        paint.shader = LinearGradient(left, top, right, bottom, intArrayOf(0xE0FFFFFF.toInt(), 0x227CB9DD, 0xAABDEBFF.toInt()),
            floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(outline, paint)
        paint.shader = null
        val fg = if (Color.red(colors.primary) + Color.green(colors.primary) + Color.blue(colors.primary) < 300) colors.primary else Color.WHITE
        // End lenses track the morph rather than changing layout or capturing a backdrop.
        val lens = radius * .72f
        val lx = left + radius
        val rx = right - radius
        drawLens(canvas, lx, cy, lens)
        val contentAlpha = ((scale - .30f) / .50f).coerceIn(0f, 1f)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * density; paint.strokeCap = Paint.Cap.ROUND
        paint.color = fg
        canvas.drawCircle(lx, cy, lens * .38f, paint)
        canvas.drawLine(lx, cy, lx, cy - lens * .23f, paint)
        canvas.drawLine(lx, cy, lx + lens * .19f, cy + lens * .12f, paint)
        if (contentAlpha > 0f) {
            drawLens(canvas, rx, cy, lens, contentAlpha)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * density; paint.strokeCap = Paint.Cap.ROUND
            paint.color = alpha(fg, contentAlpha)
            canvas.drawLine(rx - 5f * density, cy + 2f * density, rx, cy - 3f * density, paint)
            canvas.drawLine(rx, cy - 3f * density, rx + 5f * density, cy + 2f * density, paint)
            drawReading(canvas, cx, cy, (w - 2 * h).coerceAtLeast(1f), fg, contentAlpha)
        }
    }

    private fun drawLens(canvas: Canvas, x: Float, y: Float, r: Float, opacity: Float = 1f) {
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(x - r * .25f, y - r * .32f, r * 1.45f,
            intArrayOf(alpha(0xFFCFEDFF.toInt(), .36f * opacity), alpha(colors.panel, .65f * opacity), alpha(0xFF778FB3.toInt(), .22f * opacity)),
            floatArrayOf(0f, .58f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, paint)
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = density
        paint.color = alpha(Color.WHITE, .46f * opacity)
        canvas.drawCircle(x, y, r, paint)
    }

    private fun drawReading(canvas: Canvas, x: Float, y: Float, available: Float, fg: Int, opacity: Float) {
        paint.shader = null; paint.style = Paint.Style.FILL; paint.typeface = type
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 9f * density * resources.configuration.fontScale.coerceAtMost(1.3f)
        if (paint.measureText(period) > available) paint.textSize *= available / paint.measureText(period)
        paint.color = alpha(fg, opacity * .83f)
        canvas.drawText(period, x, y - 9f * density, paint)
        paint.textSize = 25f * density * resources.configuration.fontScale.coerceAtMost(1.5f)
        if (paint.measureText(value) > available) paint.textSize *= available / paint.measureText(value)
        paint.color = alpha(fg, opacity)
        val base = y + 17f * density
        if (roll >= 1f || oldValue.length != value.length || !value.matches(TIMER)) {
            canvas.drawText(value, x, base, paint)
            return
        }
        val digitWidth = ('0'..'9').maxOf { paint.measureText(it.toString()) }
        val colonWidth = paint.measureText(":")
        val totalWidth = value.sumOf { (if (it == ':') colonWidth else digitWidth).toDouble() }.toFloat()
        if (totalWidth > available) paint.textSize *= available / totalWidth
        val dw = ('0'..'9').maxOf { paint.measureText(it.toString()) }
        val cw = paint.measureText(":")
        var left = x - value.sumOf { (if (it == ':') cw else dw).toDouble() }.toFloat() / 2f
        val line = paint.fontSpacing
        paint.textAlign = Paint.Align.CENTER
        value.forEachIndexed { i, digit ->
            val cell = if (digit == ':') cw else dw
            val center = left + cell / 2f
            if (digit == oldValue[i] || digit == ':') {
                canvas.drawText(digit.toString(), center, base, paint)
            } else {
                canvas.save()
                canvas.clipRect(left, base + paint.ascent(), left + cell, base + paint.descent())
                canvas.drawText(oldValue[i].toString(), center, base - line * roll, paint)
                canvas.drawText(digit.toString(), center, base + line * (1f - roll), paint)
                canvas.restore()
            }
            left += cell
        }
    }

    companion object {
        private val TIMER = Regex("\\d{2,}:\\d{2}:\\d{2}")
        internal fun spring(t: Float): Float {
            if (t <= 0f) return 0f
            if (t >= 1f) return 1f
            return SpringMotion.progress(t, SpringMotion.settle).coerceIn(0f, 1.08f)
        }
        private fun alpha(color: Int, amount: Float) = (color and 0x00FFFFFF) or ((amount.coerceIn(0f, 1f) * 255).toInt() shl 24)
        private fun blend(a: Int, b: Int, t: Float) = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    }
}
