package com.personal.sotwidget

import android.content.Context

object WidgetPreferences {
    const val FILE = "sot_widget_preferences"
    const val KEY_THEME = "widget_theme"

    const val AMOLED = 0
    const val LIGHT = 1
    const val LIQUID_GLASS = 2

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
}
