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
                ChargeTracker.syncChargingState(context)
                WidgetUpdater.schedule(context)
                WidgetUpdater.refresh(context)
            }
        }
    }
}
