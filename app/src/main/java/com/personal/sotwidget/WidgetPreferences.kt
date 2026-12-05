package com.personal.sotwidget

import android.content.Context

object WidgetPreferences {
    const val FILE = "sot_widget_preferences"
    const val KEY_THEME = "widget_theme"
    const val KEY_TRACKING_MODE = "tracking_mode"
    const val KEY_LAST_FULL_CHARGE = "last_full_charge"
    const val KEY_CHARGE_SESSION_RECORDED = "charge_session_recorded"

    const val AMOLED = 0
    const val LIGHT = 1
    const val LIQUID_GLASS = 2

    const val SINCE_MIDNIGHT = 0
    const val SINCE_RESTART = 1
    const val SINCE_FULL_CHARGE = 2

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun theme(context: Context): Int =
        prefs(context).getInt(KEY_THEME, AMOLED).coerceIn(AMOLED, LIQUID_GLASS)

    fun setTheme(context: Context, theme: Int) {
        prefs(context).edit().putInt(KEY_THEME, theme.coerceIn(AMOLED, LIQUID_GLASS)).apply()
    }

    fun trackingMode(context: Context): Int =
        prefs(context).getInt(KEY_TRACKING_MODE, SINCE_MIDNIGHT)
            .coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)

    fun setTrackingMode(context: Context, mode: Int) {
        prefs(context).edit()
            .putInt(KEY_TRACKING_MODE, mode.coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE))
            .apply()
    }

    fun lastFullCharge(context: Context): Long = prefs(context).getLong(KEY_LAST_FULL_CHARGE, 0L)

    fun setLastFullCharge(context: Context, timestamp: Long) {
        prefs(context).edit().putLong(KEY_LAST_FULL_CHARGE, timestamp).apply()
    }

    fun chargeSessionRecorded(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CHARGE_SESSION_RECORDED, false)

    fun setChargeSessionRecorded(context: Context, recorded: Boolean) {
        prefs(context).edit().putBoolean(KEY_CHARGE_SESSION_RECORDED, recorded).apply()
    }
}
