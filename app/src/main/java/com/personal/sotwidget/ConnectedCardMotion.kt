package com.personal.sotwidget

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver

/** Native bounds-based connected entrance, without retaining a screenshot or overlay. */
object ConnectedCardMotion {
    fun visibleBounds(view: View): Rect? {
        val r = Rect()
        return if (view.getGlobalVisibleRect(r) && !r.isEmpty) r else null
    }
    internal fun scale(source: Int, target: Int): Float =
        if(source <= 0 || target <= 0) 1f else (source.toFloat()/target).coerceIn(.22f,1.6f)
    fun enter(view: View, origin: Rect, stillCurrent: () -> Boolean) {
        if(!MotionPolicy.enabled(view.context)) return
        val observer = view.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if(observer.isAlive) observer.removeOnPreDrawListener(this)
                else view.viewTreeObserver.removeOnPreDrawListener(this)
                if(!stillCurrent() || !view.isAttachedToWindow || view.width<=0 || view.height<=0) return true
                val dest=visibleBounds(view) ?: return true
                view.pivotX=0f; view.pivotY=0f
                view.translationX=(origin.left-dest.left).toFloat()
                view.translationY=(origin.top-dest.top).toFloat()
                view.scaleX=scale(origin.width(),view.width)
                view.scaleY=scale(origin.height(),view.height)
                view.alpha=.86f
                view.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(420L).setStartDelay(0L).setInterpolator(MotionPolicy.easing).start()
                return true
            }
        })
    }
    /** Touch compression, released through bounded overshoot; leave click and scroll handling native. */
    fun installPress(view: View) {
        view.setOnTouchListener { v, event ->
            if(!MotionPolicy.enabled(v.context)) { MotionPolicy.reset(v); return@setOnTouchListener false }
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(.975f).scaleY(.975f).setStartDelay(0L)
                    .setDuration(100L).setInterpolator(MotionPolicy.easing).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f)
                    .setStartDelay(0L).setDuration(240L)
                    .setInterpolator(android.view.animation.OvershootInterpolator(.8f)).start()
            }
            false
        }
    }
}
