package com.personal.sotwidget

import android.content.Context

object WidgetPreferences {
    const val FILE = "sot_widget_preferences"
    const val KEY_THEME = "widget_theme"
    const val KEY_TRACKING_MODE = "tracking_mode"
    const val KEY_LAST_FULL_CHARGE = "last_full_charge" // Legacy fallback
    const val KEY_CHARGE_SESSION_RECORDED = "charge_session_recorded" // Legacy only
    const val KEY_LAST_CHARGE = "last_charge"
    const val KEY_CHARGING_STARTED_AT = "charging_started_at"
    const val KEY_LAST_CHARGE_DURATION = "last_charge_duration"
    const val KEY_CHARGE_CYCLE_COUNT = "charge_cycle_count"
    const val KEY_IS_CHARGING = "is_charging"
    const val KEY_ACCENT = "widget_accent"
    const val KEY_CORNER = "widget_corner"

    const val AMOLED = 0
    const val LIGHT = 1
    const val LIQUID_GLASS = 2
    const val NEO_PIXEL = 3
    const val LUMINOUS = 4

    const val ACCENT_CYAN = 0
    const val ACCENT_EMERALD = 1
    const val ACCENT_VIOLET = 2
    const val ACCENT_AMBER = 3

    const val CORNER_SOFT = 0
    const val CORNER_ROUNDED = 1
    const val CORNER_PILL = 2

    const val SINCE_MIDNIGHT = 0
    const val SINCE_RESTART = 1
    const val SINCE_LAST_CHARGE = 2
    const val SINCE_FULL_CHARGE = SINCE_LAST_CHARGE // Backward-compatible alias

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun theme(context: Context): Int =
        prefs(context).getInt(KEY_THEME, AMOLED).coerceIn(AMOLED, LUMINOUS)

    fun setTheme(context: Context, theme: Int) {
        prefs(context).edit().putInt(KEY_THEME, theme.coerceIn(AMOLED, LUMINOUS)).apply()
    }

    fun accent(context: Context): Int = prefs(context).getInt(KEY_ACCENT, ACCENT_CYAN).coerceIn(ACCENT_CYAN, ACCENT_AMBER)

    fun setAccent(context: Context, accent: Int) { prefs(context).edit().putInt(KEY_ACCENT, accent.coerceIn(ACCENT_CYAN, ACCENT_AMBER)).apply() }

    fun corner(context: Context): Int = prefs(context).getInt(KEY_CORNER, CORNER_ROUNDED).coerceIn(CORNER_SOFT, CORNER_PILL)

    fun setCorner(context: Context, corner: Int) { prefs(context).edit().putInt(KEY_CORNER, corner.coerceIn(CORNER_SOFT, CORNER_PILL)).apply() }

    fun trackingMode(context: Context): Int =
        prefs(context).getInt(KEY_TRACKING_MODE, SINCE_MIDNIGHT)
            .coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)

    fun setTrackingMode(context: Context, mode: Int) {
        prefs(context).edit()
            .putInt(KEY_TRACKING_MODE, mode.coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE))
            .apply()
    }

    fun lastCharge(context: Context): Long {
        val stored = prefs(context).getLong(KEY_LAST_CHARGE, 0L)
        return if (stored > 0L) stored else prefs(context).getLong(KEY_LAST_FULL_CHARGE, 0L)
    }
    fun chargingStartedAt(context: Context): Long = prefs(context).getLong(KEY_CHARGING_STARTED_AT, 0L)
    fun lastChargeDuration(context: Context): Long = prefs(context).getLong(KEY_LAST_CHARGE_DURATION, 0L)
    fun chargeCycleCount(context: Context): Int = prefs(context).getInt(KEY_CHARGE_CYCLE_COUNT, 0)
    fun isCharging(context: Context): Boolean = prefs(context).getBoolean(KEY_IS_CHARGING, false)
}
