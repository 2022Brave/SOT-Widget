package com.personal.sotwidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootChargeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                ChargeTracker.onPowerConnected(context)
                WidgetUpdater.reconcilePowerEvent(context)
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                ChargeTracker.onPowerDisconnected(context)
                WidgetUpdater.reconcilePowerEvent(context)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                ChargeTracker.onBootCompleted(context)
                WidgetUpdater.schedule(context)
            }
            Intent.ACTION_TIME_CHANGED -> ChargeTracker.onWallClockChanged(context)
            // A zone change moves local calendar boundaries, not elapsed time.
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
            Intent.ACTION_MY_PACKAGE_REPLACED -> WidgetUpdater.schedule(context)
            else -> return
        }
        val pending = goAsync()
        WidgetUpdater.refreshFromBroadcast(context, pending)
    }
}
