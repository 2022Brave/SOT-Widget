package com.personal.sotwidget

import android.graphics.Color

/** Shared visual tokens for the app, widget style preview and launcher widgets. */
object SotTheme {
    data class Colors(val canvas: Int, val panel: Int, val border: Int, val primary: Int, val secondary: Int)

    val choices = listOf(
        "Obsidian AMOLED" to WidgetPreferences.AMOLED,
        "Light" to WidgetPreferences.LIGHT,
        "Liquid Glass" to WidgetPreferences.LIQUID_GLASS,
        "Neo Pixel" to WidgetPreferences.NEO_PIXEL,
        "Luminous" to WidgetPreferences.LUMINOUS
    )
    fun colors(theme: Int): Colors = when (theme) {
        WidgetPreferences.LIGHT -> Colors(0xFFF5F7FA.toInt(), Color.WHITE, 0xFFDEE4EB.toInt(), 0xFF0F172A.toInt(), 0xFF475569.toInt())
        WidgetPreferences.LIQUID_GLASS -> Colors(0xFF090F18.toInt(), 0xFF152231.toInt(), 0xFF405568.toInt(), Color.WHITE, 0xFFCEDBE8.toInt())
        WidgetPreferences.NEO_PIXEL -> Colors(0xFF101514.toInt(), 0xFF18221D.toInt(), 0xFF496658.toInt(), 0xFFF3FFF5.toInt(), 0xFFA9C5B1.toInt())
        WidgetPreferences.LUMINOUS -> Colors(0xFF100D1B.toInt(), 0xFF211A35.toInt(), 0xFF51466D.toInt(), 0xFFF8F4FF.toInt(), 0xFFC8BDE2.toInt())
        else -> Colors(Color.BLACK, 0xFF141417.toInt(), 0xFF303036.toInt(), 0xFFF4F4F5.toInt(), 0xFFAAAFB8.toInt())
    }
    fun accent(choice: Int): Int = when (choice) {
        WidgetPreferences.ACCENT_EMERALD -> 0xFF34D399.toInt()
        WidgetPreferences.ACCENT_VIOLET -> 0xFFA78BFA.toInt()
        WidgetPreferences.ACCENT_AMBER -> 0xFFFBBF24.toInt()
        else -> 0xFF00D9F5.toInt()
    }
    fun readableAccent(theme: Int, choice: Int): Int =
        if (theme != WidgetPreferences.LIGHT) accent(choice) else when (choice) {
            WidgetPreferences.ACCENT_EMERALD -> 0xFF087A54.toInt()
            WidgetPreferences.ACCENT_VIOLET -> 0xFF6546BC.toInt()
            WidgetPreferences.ACCENT_AMBER -> 0xFF895900.toInt()
            else -> 0xFF006B80.toInt()
        }

    fun widgetBackground(theme: Int, corner: Int, finish: Int = WidgetPreferences.GLASS_STANDARD): Int {
        if (theme == WidgetPreferences.LIQUID_GLASS) {
            when (finish) {
                WidgetPreferences.GLASS_CLEAR -> return when (corner) {
                    WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_clear_glass_soft
                    WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_clear_glass_pill
                    else -> R.drawable.bg_widget_clear_glass_rounded
                }
                WidgetPreferences.GLASS_FROSTED -> return when (corner) {
                    WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_frosted_glass_soft
                    WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_frosted_glass_pill
                    else -> R.drawable.bg_widget_frosted_glass_rounded
                }
                WidgetPreferences.GLASS_AURORA -> return when (corner) {
                    WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_aurora_glass_soft
                    WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_aurora_glass_pill
                    else -> R.drawable.bg_widget_aurora_glass_rounded
                }
                WidgetPreferences.GLASS_SMOKED -> return when (corner) {
                    WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_smoked_glass_soft
                    WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_smoked_glass_pill
                    else -> R.drawable.bg_widget_smoked_glass_rounded
                }
            }
        }
        return when (theme) {
        WidgetPreferences.LIGHT -> when (corner) {
            WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_light_soft
            WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_light_pill
            else -> R.drawable.bg_widget_light_rounded
        }
        WidgetPreferences.LIQUID_GLASS -> when (corner) {
            WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_liquid_glass_soft
            WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_liquid_glass_pill
            else -> R.drawable.bg_widget_liquid_glass_rounded
        }
        WidgetPreferences.NEO_PIXEL -> when (corner) {
            WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_neo_pixel_soft
            WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_neo_pixel_pill
            else -> R.drawable.bg_widget_neo_pixel_rounded
        }
        WidgetPreferences.LUMINOUS -> when (corner) {
            WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_luminous_soft
            WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_luminous_pill
            else -> R.drawable.bg_widget_luminous_rounded
        }
        else -> when (corner) {
            WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_amoled_soft
            WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_amoled_pill
            else -> R.drawable.bg_widget_amoled_rounded
        }
        }
    }
}
