package com.personal.sotwidget

import android.animation.ValueAnimator
import android.content.Context
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator

/** One motion preference and timing vocabulary across the app; no timer-driven animation loops. */
object MotionPolicy {
    private const val PREFS = "sot_motion"
    val easing = PathInterpolator(.2f, .8f, .2f, 1f)
    val springEase = android.animation.TimeInterpolator { SpringMotion.progress(it, SpringMotion.soft).coerceIn(0f, 1f) }
    val springPop = android.animation.TimeInterpolator { SpringMotion.progress(it, SpringMotion.pop).coerceIn(0f, 1.12f) }
    fun prefersMotion(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)
    fun setPrefersMotion(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
    }
    fun enabled(context: Context) = prefersMotion(context) && ValueAnimator.areAnimatorsEnabled() &&
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode != true
    fun reset(view: View) {
        view.animate().cancel()
        view.alpha = 1f; view.translationX = 0f; view.translationY = 0f
        view.scaleX = 1f; view.scaleY = 1f
    }
    fun enter(view: View, offsetDp: Float, delay: Long = 0L, horizontal: Boolean = false) {
        reset(view)
        if (!enabled(view.context)) return
        view.alpha = 0f
        val offset = offsetDp * view.resources.displayMetrics.density
        if (horizontal) view.translationX = offset else view.translationY = offset
        view.animate().alpha(1f).translationX(0f).translationY(0f)
            .setStartDelay(delay).setDuration(340L).setInterpolator(springEase).start()
    }
    fun revealChildren(parent: ViewGroup, limit: Int = 6, from: Int = 0) {
        for (i in from until minOf(parent.childCount, from + limit)) enter(parent.getChildAt(i), 12f, (i - from) * 32L)
    }
    fun pop(view: View) {
        reset(view)
        if (!enabled(view.context)) return
        view.scaleX = .93f; view.scaleY = .93f
        view.animate().scaleX(1f).scaleY(1f).setStartDelay(0L).setDuration(380L).setInterpolator(springPop).start()
    }
    private fun canAnimate(view: View) = enabled(view.context) && view.isAttachedToWindow &&
        view.isShown && view.windowVisibility == View.VISIBLE

    /** Feedback outside the touch target keeps the native SeekBar hit region unchanged. */
    fun sliderPress(label: View, pressed: Boolean) {
        if (!canAnimate(label)) { reset(label); return }
        label.animate().cancel()
        label.pivotX = if (label.layoutDirection == View.LAYOUT_DIRECTION_RTL) label.width.toFloat() else 0f
        val scale = if (pressed) 1.035f else 1f
        label.animate().scaleX(scale).scaleY(scale).setStartDelay(0L)
            .setDuration(if (pressed) 130L else 320L)
            .setInterpolator(if (pressed) easing else springPop).start()
    }

    /** Reveal the actual observation, never interpolate or fabricate sensor values. */
    fun metricChange(view: View) {
        if (!canAnimate(view)) { reset(view); return }
        view.animate().cancel()
        view.alpha = .86f
        view.translationY = 2f * view.resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f).setStartDelay(0L)
            .setDuration(240L).setInterpolator(springEase).start()
    }
}
