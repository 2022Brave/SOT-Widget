package com.personal.sotwidget

import android.app.Activity
import android.content.Context
import android.os.PowerManager
import java.util.Locale

/** A display-rate preference, never an override of OS or vendor display policy. */
object DisplayRefreshPolicy {
    private const val PREFS = "sot_display_preferences"
    private const val KEY_HIGHEST = "prefer_highest_refresh_rate"

    data class Mode(val width: Int, val height: Int, val rate: Float)
    data class Snapshot(val current: Float?, val maximum: Float?) {
        val currentLabel: String get() = format(current)
        val maximumLabel: String get() = format(maximum)
        private fun format(value: Float?): String =
            if (value == null || !value.isFinite() || value <= 0f) "Unavailable"
            else String.format(Locale.getDefault(), "%.1f Hz", value)
    }

    fun prefersHighest(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HIGHEST, true)

    fun setPrefersHighest(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HIGHEST, enabled).apply()
    }

    internal fun highestSameResolution(current: Mode, modes: List<Mode>): Float? =
        (modes + current).filter { it.width == current.width && it.height == current.height &&
            it.rate.isFinite() && it.rate > 0f }.maxOfOrNull { it.rate }

    fun snapshot(activity: Activity): Snapshot = try {
        val display = activity.display
        if (display == null) Snapshot(null, null) else {
            val current = display.mode
            val mode = Mode(current.physicalWidth, current.physicalHeight, current.refreshRate)
            val modes = display.supportedModes.map { Mode(it.physicalWidth, it.physicalHeight, it.refreshRate) }
            Snapshot(display.refreshRate, highestSameResolution(mode, modes))
        }
    } catch (_: RuntimeException) { Snapshot(null, null) }

    internal fun mayRequestMaximum(saver: Boolean, thermal: Int, motion: Boolean): Boolean =
        !saver && thermal < PowerManager.THERMAL_STATUS_MODERATE && motion

    fun apply(activity: Activity) {
        if (!prefersHighest(activity)) { clear(activity); return }
        val power=activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if(power==null || !mayRequestMaximum(power.isPowerSaveMode,
            runCatching { power.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_MODERATE),
            MotionPolicy.enabled(activity))) { clear(activity); return }
        try {
            val d = activity.display ?: return
            val current = d.mode
            val best = (d.supportedModes.toList() + current)
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight &&
                    it.refreshRate.isFinite() && it.refreshRate > 0f }.maxByOrNull { it.refreshRate }
            setPreference(activity, best?.refreshRate ?: 0f, best?.modeId ?: 0)
        } catch (_: RuntimeException) { clear(activity) }
    }

    fun clear(activity: Activity) = setPreference(activity, 0f)

    private fun setPreference(activity: Activity, rate: Float, modeId: Int = 0) {
        try {
            val attributes = activity.window.attributes
            // Request the fastest same-resolution mode; Android may override it.
            if (attributes.preferredRefreshRate != rate || attributes.preferredDisplayModeId != modeId) {
                attributes.preferredDisplayModeId = modeId
                attributes.preferredRefreshRate = rate
                activity.window.attributes = attributes
            }
        } catch (_: RuntimeException) {
            // The default system display policy remains available on unsupported devices.
        }
    }
}
