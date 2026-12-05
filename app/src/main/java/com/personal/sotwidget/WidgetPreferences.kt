package com.personal.sotwidget

import android.content.Context

object WidgetPreferences {
    const val FILE = "sot_widget_preferences"
    const val KEY_THEME = "widget_theme"
    const val KEY_TRACKING_MODE = "tracking_mode"
    const val KEY_LAST_FULL_CHARGE = "last_full_charge"

    const val AMOLED = 0
    const val LIGHT = 1
    const val LIQUID_GLASS = 2

    const val SINCE_MIDNIGHT = 0
    const val SINCE_RESTART = 1
    const val SINCE_FULL_CHARGE = 2

    fun theme(context: Context): Int =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt(KEY_THEME, AMOLED)
            .coerceIn(AMOLED, LIQUID_GLASS)

    fun setTheme(context: Context, theme: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_THEME, theme.coerceIn(AMOLED, LIQUID_GLASS))
            .apply()
    }

    fun trackingMode(context: Context): Int =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt(KEY_TRACKING_MODE, SINCE_MIDNIGHT)
            .coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)

    fun setTrackingMode(context: Context, mode: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_TRACKING_MODE, mode.coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE))
            .apply()
    }

    fun lastFullCharge(context: Context): Long =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_FULL_CHARGE, 0L)

    fun setLastFullCharge(context: Context, timestamp: Long) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_FULL_CHARGE, timestamp)
            .apply()
    }
}
