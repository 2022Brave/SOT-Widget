package com.personal.sotwidget

import android.os.BatteryManager

/** Interpret public sticky-broadcast fields without inferring units or charger type. */
internal object BatteryObservation {
    data class State(val level:Int, val plugged:Int, val status:Int, val source:String,
                     val available:Boolean)

    fun from(level:Int, scale:Int, plugged:Int, status:Int, present:Boolean = true): State {
        val percent = if (present && scale > 0 && level in 0..scale)
            (level.toLong() * 100L / scale).toInt() else -1
        val knownStatus = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_DISCHARGING,
            BatteryManager.BATTERY_STATUS_NOT_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> status
            else -> BatteryManager.BATTERY_STATUS_UNKNOWN
        }
        // A missing/negative plug field is not an unplug event. A contradictory
        // unplugged+charging sticky snapshot cannot prove a connection boundary.
        val available = present && plugged >= 0 &&
            !(plugged == 0 && knownStatus == BatteryManager.BATTERY_STATUS_CHARGING)
        val source = if (!available) "Unavailable" else when (plugged) {
            0 -> "On battery"
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            // Future or combined positive flags prove external power, not a
            // specific connector, brand, protocol or fast-charge mode.
            else -> "Other source"
        }
        return State(percent, plugged, knownStatus, source, available)
    }

    fun statusKnown(status:Int):Boolean = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_DISCHARGING ||
        status == BatteryManager.BATTERY_STATUS_NOT_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
}
