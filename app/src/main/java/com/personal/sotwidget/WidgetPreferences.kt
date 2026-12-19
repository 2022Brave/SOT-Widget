package com.personal.sotwidget

import android.content.Context

object WidgetPreferences {
    const val FILE = "sot_widget_preferences"
    const val KEY_THEME = "widget_theme"
    const val KEY_TRACKING_MODE = "tracking_mode"
    // Legacy v1.0.0 preference key; retained only for migration compatibility.
    const val KEY_LAST_FULL_CHARGE = "last_full_charge"
    const val KEY_LAST_CHARGE_END = "last_charge_ended_at"
    const val KEY_CHARGE_SESSION_RECORDED = "charge_session_recorded"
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
    const val SINCE_FULL_CHARGE = 2
    fun goalMinutes(context: Context) = prefs(context).getInt("daily_goal_minutes", 480).coerceIn(15, 1440)
    fun goalMillis(context: Context) = goalMinutes(context) * 60_000L
    fun goalLabel(context: Context) = SotCalculator.formattedTime(goalMillis(context))
    fun setGoalMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt("daily_goal_minutes", minutes.coerceIn(15, 1440)).apply()
    }
    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun widgetModeKey(widgetId: Int) = "widget_tracking_mode_$widgetId"
    private fun widgetOpacityKey(widgetId: Int) = "widget_opacity_$widgetId"
    private fun widgetThemeKey(widgetId: Int) = "widget_theme_$widgetId"
    private fun widgetAccentKey(widgetId: Int) = "widget_accent_$widgetId"
    private fun widgetCornerKey(widgetId: Int) = "widget_corner_$widgetId"
    private fun widgetShowBatteryKey(widgetId: Int) = "widget_show_battery_$widgetId"
    private fun widgetShowRingKey(widgetId: Int) = "widget_show_ring_$widgetId"
    fun trackingMode(context: Context, widgetId: Int): Int =
        prefs(context).getInt(widgetModeKey(widgetId), trackingMode(context)).coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)
    fun setTrackingMode(context: Context, widgetId: Int, value: Int) {
        prefs(context).edit().putInt(widgetModeKey(widgetId), value.coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)).apply()
    }
    fun opacity(context: Context, widgetId: Int): Int =
        prefs(context).getInt(widgetOpacityKey(widgetId), 100).coerceIn(35, 100)
    fun setOpacity(context: Context, widgetId: Int, value: Int) {
        prefs(context).edit().putInt(widgetOpacityKey(widgetId), value.coerceIn(35, 100)).apply()
    }
    fun theme(context: Context, widgetId: Int): Int =
        prefs(context).getInt(widgetThemeKey(widgetId), -1).let {
            if (it in AMOLED..LUMINOUS) it else theme(context)
        }
    fun setTheme(context: Context, widgetId: Int, value: Int) {
        prefs(context).edit().putInt(widgetThemeKey(widgetId), value.coerceIn(AMOLED, LUMINOUS)).apply()
    }
    fun accent(context: Context, widgetId: Int): Int =
        prefs(context).getInt(widgetAccentKey(widgetId), -1).let {
            if (it in ACCENT_CYAN..ACCENT_AMBER) it else accent(context)
        }
    fun setAccent(context: Context, widgetId: Int, value: Int) {
        prefs(context).edit().putInt(widgetAccentKey(widgetId), value.coerceIn(ACCENT_CYAN, ACCENT_AMBER)).apply()
    }
    fun corner(context: Context, widgetId: Int): Int =
        prefs(context).getInt(widgetCornerKey(widgetId), -1).let {
            if (it in CORNER_SOFT..CORNER_PILL) it else corner(context)
        }
    fun setCorner(context: Context, widgetId: Int, value: Int) {
        prefs(context).edit().putInt(widgetCornerKey(widgetId), value.coerceIn(CORNER_SOFT, CORNER_PILL)).apply()
    }
    fun showBattery(context: Context, widgetId: Int): Boolean =
        prefs(context).getBoolean(widgetShowBatteryKey(widgetId), true)
    fun setShowBattery(context: Context, widgetId: Int, value: Boolean) {
        prefs(context).edit().putBoolean(widgetShowBatteryKey(widgetId), value).apply()
    }
    fun showRing(context: Context, widgetId: Int): Boolean =
        prefs(context).getBoolean(widgetShowRingKey(widgetId), true)
    fun setShowRing(context: Context, widgetId: Int, value: Boolean) {
        prefs(context).edit().putBoolean(widgetShowRingKey(widgetId), value).apply()
    }
    const val GLASS_STANDARD = 0
    const val GLASS_CLEAR = 1
    const val GLASS_SMOKED = 2
    const val GLASS_FROSTED = 3
    const val GLASS_AURORA = 4
    const val TYPE_CLASSIC = 0
    const val TYPE_EDITORIAL = 1
    const val TYPE_DIGITAL = 2
    private fun typographyKey(id:Int) = "widget_typography_$id"
    fun typography(context:Context,id:Int) = prefs(context).getInt(typographyKey(id),TYPE_CLASSIC).coerceIn(TYPE_CLASSIC,TYPE_DIGITAL)
    fun setTypography(context:Context,id:Int,value:Int) {
        prefs(context).edit().putInt(typographyKey(id),value.coerceIn(TYPE_CLASSIC,TYPE_DIGITAL)).apply()
    }
    const val DASHBOARD_BALANCED = 0
    const val DASHBOARD_TRENDS = 1
    const val DASHBOARD_APPS = 2
    private fun dashboardFocusKey(id:Int) = "widget_dashboard_focus_$id"
    fun dashboardFocus(context:Context,id:Int) = prefs(context).getInt(dashboardFocusKey(id),DASHBOARD_BALANCED).coerceIn(DASHBOARD_BALANCED,DASHBOARD_APPS)
    fun setDashboardFocus(context:Context,id:Int,focus:Int) {
        prefs(context).edit().putInt(dashboardFocusKey(id),focus.coerceIn(DASHBOARD_BALANCED,DASHBOARD_APPS)).apply()
    }
    private fun glassFinishKey(id: Int) = "widget_glass_finish_$id"
    fun glassFinish(context: Context, id: Int) = prefs(context).getInt(glassFinishKey(id), GLASS_STANDARD).coerceIn(GLASS_STANDARD, GLASS_AURORA)
    fun setGlassFinish(context: Context, id: Int, finish: Int) {
        prefs(context).edit().putInt(glassFinishKey(id), finish.coerceIn(GLASS_STANDARD, GLASS_AURORA)).apply()
    }
    private fun chargeStyleKey(widgetId: Int) = "widget_charge_style_$widgetId"
    private fun chargeArtKey(widgetId: Int) = "widget_charge_art_$widgetId"
    fun chargingStyleOverride(context: Context, widgetId: Int): ChargingStyle? =
        ChargingStyle.values().firstOrNull { it.name == prefs(context).getString(chargeStyleKey(widgetId), null) }
    fun chargingStyle(context: Context, widgetId: Int): ChargingStyle =
        chargingStyleOverride(context, widgetId) ?: ChargingExperience.style(context)
    fun setChargingStyle(context: Context, widgetId: Int, style: ChargingStyle?) {
        prefs(context).edit().apply {
            if (style == null) remove(chargeStyleKey(widgetId)) else putString(chargeStyleKey(widgetId), style.name)
        }.apply()
    }
    fun showChargingArtwork(context: Context, widgetId: Int) = prefs(context).getBoolean(chargeArtKey(widgetId), true)
    fun setShowChargingArtwork(context: Context, widgetId: Int, show: Boolean) {
        prefs(context).edit().putBoolean(chargeArtKey(widgetId), show).apply()
    }
    private fun telemetryPeriodKey(id: Int) = "widget_telemetry_period_$id"
    fun telemetryPeriod(context: Context, id: Int, default: Int = 1): Int =
        WidgetHistoryPeriod.normalize(prefs(context).getInt(telemetryPeriodKey(id),default),default)
    fun setTelemetryPeriod(context: Context, id: Int, days: Int) {
        prefs(context).edit().putInt(telemetryPeriodKey(id),WidgetHistoryPeriod.normalize(days)).apply()
    }
    fun clearWidget(context: Context, widgetId: Int) {
        prefs(context).edit()
            .remove(widgetModeKey(widgetId)).remove(widgetOpacityKey(widgetId))
            .remove(widgetThemeKey(widgetId)).remove(widgetAccentKey(widgetId))
            .remove(widgetCornerKey(widgetId)).remove(widgetShowBatteryKey(widgetId))
            .remove(widgetShowRingKey(widgetId)).remove(chargeStyleKey(widgetId)).remove(chargeArtKey(widgetId)).remove(glassFinishKey(widgetId)).remove(dashboardFocusKey(widgetId)).remove(typographyKey(widgetId)).remove(telemetryPeriodKey(widgetId)).apply()
    }
    fun theme(context: Context) = prefs(context).getInt(KEY_THEME, AMOLED).coerceIn(AMOLED, LUMINOUS)
    fun setTheme(context: Context, value: Int) { prefs(context).edit().putInt(KEY_THEME, value.coerceIn(AMOLED, LUMINOUS)).apply() }
    fun accent(context: Context) = prefs(context).getInt(KEY_ACCENT, ACCENT_CYAN).coerceIn(ACCENT_CYAN, ACCENT_AMBER)
    fun setAccent(context: Context, value: Int) { prefs(context).edit().putInt(KEY_ACCENT, value.coerceIn(ACCENT_CYAN, ACCENT_AMBER)).apply() }
    fun corner(context: Context) = prefs(context).getInt(KEY_CORNER, CORNER_ROUNDED).coerceIn(CORNER_SOFT, CORNER_PILL)
    fun setCorner(context: Context, value: Int) { prefs(context).edit().putInt(KEY_CORNER, value.coerceIn(CORNER_SOFT, CORNER_PILL)).apply() }
    fun trackingMode(context: Context) = prefs(context).getInt(KEY_TRACKING_MODE, SINCE_MIDNIGHT).coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)
    fun setTrackingMode(context: Context, value: Int) { prefs(context).edit().putInt(KEY_TRACKING_MODE, value.coerceIn(SINCE_MIDNIGHT, SINCE_FULL_CHARGE)).apply() }
    // Kept as an internal compatibility alias; the stored value is now the last unplug timestamp.
    fun lastFullCharge(context: Context) = prefs(context).getLong(KEY_LAST_CHARGE_END, 0L)
    fun setLastFullCharge(context: Context, timestamp: Long) { prefs(context).edit().putLong(KEY_LAST_CHARGE_END, timestamp).apply() }
    fun chargeSessionRecorded(context: Context) = prefs(context).getBoolean(KEY_CHARGE_SESSION_RECORDED, false)
    fun setChargeSessionRecorded(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_CHARGE_SESSION_RECORDED, value).apply() }
}
