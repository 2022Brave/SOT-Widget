package com.personal.sotwidget

import android.app.Activity
import android.content.Context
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

    fun apply(activity: Activity) {
        val rate = if (prefersHighest(activity)) snapshot(activity).maximum ?: 0f else 0f
        setPreference(activity, rate)
    }

    fun clear(activity: Activity) = setPreference(activity, 0f)

    private fun setPreference(activity: Activity, rate: Float) {
        try {
            val attributes = activity.window.attributes
            // A refresh-rate hint avoids forcing a resolution switch or a specific display mode.
            if (attributes.preferredRefreshRate != rate || attributes.preferredDisplayModeId != 0) {
                attributes.preferredDisplayModeId = 0
                attributes.preferredRefreshRate = rate
                activity.window.attributes = attributes
            }
        } catch (_: RuntimeException) {
            // The default system display policy remains available on unsupported devices.
        }
    }
}
