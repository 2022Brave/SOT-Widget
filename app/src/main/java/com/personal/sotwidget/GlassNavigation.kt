package com.personal.sotwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.widget.LinearLayout

/** One moving selection surface, rather than independently animated navigation buttons. */
class GlassNavigation(context: Context) : LinearLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var colors = SotTheme.colors(WidgetPreferences.AMOLED)
    private var accent = SotTheme.accent(WidgetPreferences.ACCENT_CYAN)
    private var position = 0f
    private var edges = SpringMotion.Edges(0f, 0f)
    private var target = 0
    private var animator: ValueAnimator? = null
    private var initialized = false
    private var glass = false
    private var rail: GlassSurfaceDrawable? = null
    private var lens: GlassSurfaceDrawable? = null
    fun setGlassEnabled(enabled: Boolean) {
        glass = enabled
        if (enabled) rebuildGlass() else { rail = null; lens = null }
        invalidate()
    }
    private fun rebuildGlass() {
        val d = resources.displayMetrics.density
        rail = GlassSurfaceDrawable(context, colors, accent, 23*d, false)
        lens = GlassSurfaceDrawable(context, colors, accent, 17*d, true)
    }
    fun setPalette(value: SotTheme.Colors, tint: Int) {
        colors=value; accent=tint
        if(glass) rebuildGlass()
        refreshTints(); invalidate()
    }
    fun selectTab(index: Int, animate: Boolean) {
        if(index !in 0 until childCount) return
        if(initialized && target==index) {
            if(!animate || !MotionPolicy.enabled(context)) finishMotion()
            return
        }
        target=index
        animator?.cancel()
        val from=edges
        if(!initialized || !animate || !MotionPolicy.enabled(context) || !isAttachedToWindow || !isShown || windowVisibility!=VISIBLE || !hasWindowFocus()) {
            position=index.toFloat(); edges=SpringMotion.Edges(position, position); initialized=true; refreshTints(); invalidate(); return
        }
        animator=ValueAnimator.ofFloat(0f,1f).apply {
            duration=540L; interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener {
                edges=SpringMotion.dockEdges(from,index.toFloat(),it.animatedValue as Float,childCount-1)
                position=edges.center
                refreshTints(); invalidate()
            }
            start()
        }
    }
    fun finishMotion() {
        animator?.cancel(); animator=null; position=target.toFloat(); edges=SpringMotion.Edges(position,position); refreshTints(); invalidate()
    }
    fun refreshTints() {
        // Text remains legible as the indicator travels across intervening tabs.
        val contrast = if (androidx.core.graphics.ColorUtils.calculateLuminance(accent) > .36) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        for (i in 0 until childCount) {
            val child = getChildAt(i) as? android.widget.TextView ?: continue
            if(child.isSelected!=(i==target)) child.isSelected=i==target
            val amount = (1f - kotlin.math.abs(position-i)*2.1f).coerceIn(0f,1f)
            val tint = mix(colors.secondary,contrast,amount)
            if (child.currentTextColor != tint) { child.setTextColor(tint); child.compoundDrawables.forEach { it?.setTint(tint) } }
        }
    }
    override fun dispatchDraw(canvas: Canvas) {
        val d=resources.displayMetrics.density
        if(width<=0 || height<=0) { super.dispatchDraw(canvas); return }
        if(glass) {
            rail?.let { it.setBounds(0,0,width,height); it.draw(canvas) }
        } else {
        rect.set(.5f*d,.5f*d,width-.5f*d,height-.5f*d)
        paint.style=Paint.Style.FILL
        paint.shader=LinearGradient(0f,0f,width.toFloat().coerceAtLeast(1f),height.toFloat().coerceAtLeast(1f),
            intArrayOf(colors.panel,colors.canvas,colors.panel),null,Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect,23*d,23*d,paint)
        paint.shader=null; paint.style=Paint.Style.STROKE; paint.color=colors.border; paint.strokeWidth=d
        canvas.drawRoundRect(rect,23*d,23*d,paint)
        }
        if(childCount>0) {
            fun edge(index:Float, leftEdge:Boolean):Float {
                val pos=index.coerceIn(0f,(childCount-1).toFloat())
                val i=pos.toInt()
                val j=(i+1).coerceAtMost(childCount-1)
                val first=getChildAt(i); val second=getChildAt(j)
                val x=if(leftEdge) first.left else first.right
                val y=if(leftEdge) second.left else second.right
                return x+(y-x)*(pos-i)
            }
            // Physical coordinates also work with RTL child order.
            val l=minOf(edge(edges.low,true),edge(edges.high,true))
            val r=maxOf(edge(edges.low,false),edge(edges.high,false))
            val child=getChildAt(position.toInt().coerceIn(0,childCount-1))
            rect.set(l,child.top.toFloat(),r,child.bottom.toFloat())
            if(rect.width()>0f && rect.height()>0f) {
                if(glass) {
                    lens?.let {
                        it.setBounds(rect.left.toInt(),rect.top.toInt(),rect.right.toInt(),rect.bottom.toInt())
                        it.draw(canvas)
                    }
                } else {
                paint.style=Paint.Style.FILL
                paint.shader=LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
                    intArrayOf(mix(accent,0xFFFFFFFF.toInt(),.32f),accent,mix(accent,0xFF000000.toInt(),.12f)),
                    floatArrayOf(0f,.45f,1f),Shader.TileMode.CLAMP)
                canvas.drawRoundRect(rect,17*d,17*d,paint)
                paint.shader=null; paint.style=Paint.Style.STROKE; paint.strokeWidth=d; paint.color=0x66FFFFFF
                canvas.drawRoundRect(rect,17*d,17*d,paint)
                }
            }
        }
        super.dispatchDraw(canvas)
    }
    override fun onDetachedFromWindow() { finishMotion(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility:Int) {
        super.onWindowVisibilityChanged(visibility)
        if(visibility != VISIBLE) finishMotion()
    }
    override fun onVisibilityAggregated(isVisible:Boolean) {
        super.onVisibilityAggregated(isVisible)
        if(!isVisible) finishMotion()
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if(!hasWindowFocus) finishMotion()
    }
    internal fun selectedTab() = target
    internal fun indicatorPosition() = position
    companion object {
        private fun mix(a:Int,b:Int,t:Float):Int {
            fun channel(shift:Int)=((((a shr shift) and 255)*(1-t)+((b shr shift) and 255)*t).toInt() and 255) shl shift
            return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
        }
    }
}
