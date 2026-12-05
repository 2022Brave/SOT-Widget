package com.personal.sotwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

object ChargeTracker {
    /**
     * A full-charge time is captured once per plug-in session. The periodic worker
     * catches the transition to 100% even if the app process is not in the foreground.
     */
    fun recordIfFullAndPlugged(context: Context) {
        if (WidgetPreferences.chargeSessionRecorded(context)) return
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL ||
            (scale > 0 && level >= scale)

        if (plugged != 0 && isFull) {
            WidgetPreferences.setLastFullCharge(context, System.currentTimeMillis())
            WidgetPreferences.setChargeSessionRecorded(context, true)
        }
    }

    fun onPowerDisconnected(context: Context) {
        WidgetPreferences.setChargeSessionRecorded(context, false)
    }
}
