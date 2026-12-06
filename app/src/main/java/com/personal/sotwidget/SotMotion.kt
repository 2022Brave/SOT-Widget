package com.personal.sotwidget

import android.content.Context
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout

/**
 * Shared motion rules for the SOT interface.
 *
 * Motion is deliberately short and restrained. All helpers respect the
 * system animator scale so users who disable animations are not forced
 * through decorative movement.
 */
object SotMotion {
    const val QUICK = 120L
    const val STANDARD = 240L
    const val EMPHASIS = 420L
    private const val STAGGER = 34L

    fun animationsEnabled(context: Context): Boolean =
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f

    fun enterChildren(context: Context, container: ViewGroup, offsetPx: Int) {
        if (!animationsEnabled(context)) return
        for (index in 0 until container.childCount) {
            val child = container.getChildAt(index)
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = offsetPx.toFloat()
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((index * STAGGER).coerceAtMost(460L))
                .setDuration(STANDARD)
                .setInterpolator(DecelerateInterpolator(1.65f))
                .start()
        }
    }

    fun installPressFeedback(context: Context, view: View) {
        if (!animationsEnabled(context)) return
        view.isHapticFeedbackEnabled = true
        view.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    target.animate().cancel()
                    target.animate()
                        .scaleX(0.975f).scaleY(0.975f)
                        .alpha(0.88f)
                        .setDuration(QUICK)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    target.animate().cancel()
                    target.animate()
                        .scaleX(1f).scaleY(1f)
                        .alpha(1f)
                        .setDuration(STANDARD)
                        .setInterpolator(OvershootInterpolator(1.15f))
                        .start()
                }
            }
            false
        }
    }

    fun animateProgress(view: View, action: () -> Unit) {
        view.animate().cancel()
        view.animate()
            .alpha(0.82f)
            .setDuration(QUICK)
            .withEndAction {
                action()
                view.animate().alpha(1f).setDuration(STANDARD)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
            .start()
    }
}
