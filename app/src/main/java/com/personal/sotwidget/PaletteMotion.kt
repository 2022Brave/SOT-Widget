package com.personal.sotwidget

import android.app.Dialog
import android.content.Context
import android.os.PowerManager
import android.view.WindowManager
import androidx.core.graphics.ColorUtils

/** Blend only palettes on the same side of light/dark contrast. */
object PaletteMotion {
    fun canBlend(old: Int, next: Int): Boolean =
        (old == WidgetPreferences.LIGHT) == (next == WidgetPreferences.LIGHT)
    fun blend(from: Int, to: Int, fraction: Float): Int =
        ColorUtils.blendARGB(from, to, fraction.coerceIn(0f, 1f))
}

/** Keep native dialog content opaque and accessible. Blur behind the window, not
 * text or input fields. The dim layer remains even when the OS disables blur. */
object GlassDialogs {
    internal fun blurRadius(density: Float, saver: Boolean, supported: Boolean): Int =
        if (saver || !supported) 0 else (24f * density).toInt().coerceIn(1, 96)

    fun apply(context: Context, dialog: Dialog) {
        val w = dialog.window ?: return
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.setDimAmount(.55f)
        // Android 12+ supports cross-window blur on capable GPUs. A permanent
        // dim fallback preserves contrast if blur becomes unavailable mid-dialog.
        runCatching {
            val radius = blurRadius(context.resources.displayMetrics.density,
                power.isPowerSaveMode, manager.isCrossWindowBlurEnabled)
            if (radius > 0) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.apply { setBlurBehindRadius(radius) }
            } else w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
    }
}
