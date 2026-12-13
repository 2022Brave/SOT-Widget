package com.personal.sotwidget

import android.graphics.Typeface

/** Use static RemoteViews-compatible XML layout variants rather than unsupported
 * reflective setTypeface calls in the launcher. Only numeric metrics change font. */
object WidgetTypography {
    val metricIds = intArrayOf(R.id.time_value,R.id.time_placeholder,R.id.telemetry_value,R.id.dashboard_battery_value,R.id.widget_ring_center,R.id.snapshot_battery,R.id.snapshot_goal_value)
    fun typeface(choice:Int):Typeface=Typeface.create(when(choice) {
        WidgetPreferences.TYPE_EDITORIAL -> "sans-serif-light"
        WidgetPreferences.TYPE_DIGITAL -> "monospace"
        else -> "sans-serif-medium"
    },Typeface.NORMAL)
    fun fit(size:Float,choice:Int):Float = if(choice==WidgetPreferences.TYPE_DIGITAL) (size*.91f).coerceAtLeast(14f) else size
    fun layout(base:Int,choice:Int):Int=when(choice) {
        WidgetPreferences.TYPE_EDITORIAL -> when(base) {
            R.layout.widget_sot_compact -> R.layout.widget_sot_compact_editorial
            R.layout.widget_sot_ring -> R.layout.widget_sot_ring_editorial
            R.layout.widget_sot_ring_wide -> R.layout.widget_sot_ring_wide_editorial
            R.layout.widget_dashboard_small -> R.layout.widget_dashboard_small_editorial
            R.layout.widget_dashboard_standard -> R.layout.widget_dashboard_standard_editorial
            R.layout.widget_dashboard_expanded -> R.layout.widget_dashboard_expanded_editorial
            R.layout.widget_telemetry_small -> R.layout.widget_telemetry_small_editorial
            R.layout.widget_telemetry_expanded -> R.layout.widget_telemetry_expanded_editorial
            else -> base
        }
        WidgetPreferences.TYPE_DIGITAL -> when(base) {
            R.layout.widget_sot_compact -> R.layout.widget_sot_compact_digital
            R.layout.widget_sot_ring -> R.layout.widget_sot_ring_digital
            R.layout.widget_sot_ring_wide -> R.layout.widget_sot_ring_wide_digital
            R.layout.widget_dashboard_small -> R.layout.widget_dashboard_small_digital
            R.layout.widget_dashboard_standard -> R.layout.widget_dashboard_standard_digital
            R.layout.widget_dashboard_expanded -> R.layout.widget_dashboard_expanded_digital
            R.layout.widget_telemetry_small -> R.layout.widget_telemetry_small_digital
            R.layout.widget_telemetry_expanded -> R.layout.widget_telemetry_expanded_digital
            else -> base
        }
        else -> base
    }
}
