package com.personal.sotwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.widget.SeekBar

/** Native progress, touch and accessibility with a deforming spring capsule. */
class ElasticSeekBar(context: Context) : SeekBar(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private var stretch = 0f
    private var animator: ValueAnimator? = null
    private var held = false
    private var bias = 0f
    private var lastTouchX=0f
    private var lastTouchTime=0L
    private var pointerId=-1

    init {
        minimumHeight = (48 * density).toInt()
        val inset = (28 * density).toInt()
        setPadding(inset, paddingTop, inset, paddingBottom)
        splitTrack = false
    }

    private fun settle(target: Float) {
        animator?.cancel()
        animator = null
        if (!MotionPolicy.enabled(context) || !isAttachedToWindow || !isShown || windowVisibility != VISIBLE || !hasWindowFocus()) {
            stretch = 0f
            bias = 0f
            invalidate()
            return
        }
        val fromStretch=stretch
        val fromBias=bias
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (target > 0f) 140L else 380L
            interpolator = if (target > 0f) MotionPolicy.easing else MotionPolicy.springPop
            addUpdateListener {
                val f=it.animatedValue as Float
                stretch = (fromStretch + (target-fromStretch)*f).coerceIn(-.20f,1f)
                bias = (fromBias*(1f-f)).coerceIn(-1f,1f)
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val accepted = super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (accepted && isEnabled) {
                held=true; pointerId=event.getPointerId(0)
                lastTouchX=event.x; lastTouchTime=event.eventTime
                settle(.45f)
            }
            MotionEvent.ACTION_MOVE -> if(held && !MotionPolicy.enabled(context)) {
                animator?.cancel(); animator=null; stretch=0f; bias=0f; invalidate()
            } else if(held) {
                val index=event.findPointerIndex(pointerId)
                if(index>=0) {
                    animator?.cancel(); animator=null
                    val x=event.getX(index)
                    val shape=ElasticDrag.shape(x-lastTouchX,event.eventTime-lastTouchTime,density,bias)
                    bias=shape.bias; stretch=shape.stretch
                    lastTouchX=x; lastTouchTime=event.eventTime
                    invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if(held && event.getPointerId(event.actionIndex)==pointerId) {
                val next=if(event.actionIndex==0) 1 else 0
                if(next<event.pointerCount) {
                    pointerId=event.getPointerId(next)
                    lastTouchX=event.getX(next); lastTouchTime=event.eventTime
                } else resetGesture()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (held) { held = false; pointerId=-1; settle(0f) }
        }
        return accepted
    }

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width-paddingRight).toFloat()
        if (right <= left || height <= 0) return
        val y = height/2f
        val fraction = ((progress-min).toFloat()/(max-min).coerceAtLeast(1)).coerceIn(0f,1f)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val x = if (rtl) right-(right-left)*fraction else left+(right-left)*fraction
        val start = if (rtl) right else left
        val tint = progressTintList?.getColorForState(drawableState,Color.CYAN) ?: Color.CYAN
        val accent = if(isEnabled) tint else androidx.core.graphics.ColorUtils.setAlphaComponent(tint,112)
        val radius = (3.5f+2f*stretch)*density
        paint.color = (accent and 0x00FFFFFF) or 0x38000000
        canvas.drawRoundRect(left-radius,y-radius,right+radius,y+radius,radius,radius,paint)
        paint.color = accent
        canvas.drawRoundRect(minOf(start,x)-radius,y-radius,maxOf(start,x)+radius,y+radius,radius,radius,paint)
        val rx=(10f+8f*stretch)*density
        val ry=(10f-2f*stretch)*density
        val leftRx=rx*(1f-.30f*bias)
        val rightRx=rx*(1f+.30f*bias)
        paint.color=(accent and 0x00FFFFFF) or 0x30000000
        canvas.drawRoundRect(x-leftRx-3*density,y-ry-3*density,x+rightRx+3*density,y+ry+3*density,ry+3*density,ry+3*density,paint)
        paint.color=accent
        canvas.drawRoundRect(x-leftRx,y-ry,x+rightRx,y+ry,ry,ry,paint)
        if(isFocused && isEnabled) {
            paint.style=Paint.Style.STROKE; paint.strokeWidth=1.5f*density
            paint.color=accent
            canvas.drawRoundRect(x-leftRx-4*density,y-ry-4*density,x+rightRx+4*density,y+ry+4*density,ry+4*density,ry+4*density,paint)
            paint.style=Paint.Style.FILL
        }
        paint.color=Color.argb(if(isEnabled) 190 else 90,255,255,255)
        canvas.drawRoundRect(x-rx*.45f,y-ry*.55f,x+rx*.45f,y-ry*.28f,2*density,2*density,paint)
    }

    private fun resetGesture() {
        animator?.cancel()
        animator=null
        stretch=0f
        bias=0f
        pointerId=-1
        held=false
        invalidate()
    }
    override fun onVisibilityAggregated(isVisible:Boolean) {
        super.onVisibilityAggregated(isVisible)
        if(!isVisible) resetGesture()
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if(!hasWindowFocus) resetGesture()
    }
    override fun onDetachedFromWindow() {
        resetGesture()
        super.onDetachedFromWindow()
    }
}
