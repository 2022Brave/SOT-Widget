package com.personal.sotwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

object ChargeTracker {
    /**
     * Records a full-charge timestamp when Android reports a full battery while
     * connected to power. Called on plug-in, app resume and scheduled refresh.
     */
    fun recordIfFullAndPlugged(context: Context) {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL ||
            (scale > 0 && level >= scale)
        if (plugged != 0 && isFull) {
            val previous = WidgetPreferences.lastFullCharge(context)
            val now = System.currentTimeMillis()
            // Avoid replacing the timestamp on every refresh while the phone stays plugged in.
            if (previous == 0L || now - previous > 30L * 60L * 1000L) {
                WidgetPreferences.setLastFullCharge(context, now)
            }
        }
    }
}
