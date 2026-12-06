package com.personal.sotwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

data class ChargeSnapshot(
    val isCharging: Boolean,
    val startedAt: Long,
    val lastChargeAt: Long,
    val lastDurationMillis: Long,
    val cycleCount: Int,
    val batteryPercent: Int
)

object ChargeTracker {
    /** A cycle is one connected-to-disconnected session, even a short top-up. */
    fun onPowerConnected(context: Context) {
        beginSession(context, System.currentTimeMillis())
        WidgetUpdater.refresh(context)
    }

    fun onPowerDisconnected(context: Context) {
        finishSession(context, System.currentTimeMillis(), true)
        WidgetUpdater.refresh(context)
    }

    /** Reconcile missed broadcasts when the app or periodic worker next runs. */
    fun syncCurrentState(context: Context) {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val now = System.currentTimeMillis()
        if (plugged && !WidgetPreferences.isCharging(context)) beginSession(context, now)
        else if (!plugged && WidgetPreferences.isCharging(context)) finishSession(context, now)
    }

    fun snapshot(context: Context): ChargeSnapshot {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
        return ChargeSnapshot(
            WidgetPreferences.isCharging(context),
            WidgetPreferences.chargingStartedAt(context),
            WidgetPreferences.lastCharge(context),
            WidgetPreferences.lastChargeDuration(context),
            WidgetPreferences.chargeCycleCount(context),
            percent
        )
    }

    private fun beginSession(context: Context, timestamp: Long) {
        val prefs = context.getSharedPreferences(WidgetPreferences.FILE, Context.MODE_PRIVATE)
        if (prefs.getBoolean(WidgetPreferences.KEY_IS_CHARGING, false)) return
        prefs.edit()
            .putBoolean(WidgetPreferences.KEY_IS_CHARGING, true)
            .putLong(WidgetPreferences.KEY_CHARGING_STARTED_AT, timestamp)
            .commit()
        BatteryIntelligence.beginSession(context)
    }

    private fun finishSession(context: Context, timestamp: Long, countUntrackedEvent: Boolean = false) {
        val prefs = context.getSharedPreferences(WidgetPreferences.FILE, Context.MODE_PRIVATE)
        val wasCharging = prefs.getBoolean(WidgetPreferences.KEY_IS_CHARGING, false)
        if (!wasCharging && !countUntrackedEvent) return
        val startedAt = prefs.getLong(WidgetPreferences.KEY_CHARGING_STARTED_AT, 0L)
        val duration = if (startedAt > 0L) (timestamp - startedAt).coerceAtLeast(0L) else 0L
        val count = prefs.getInt(WidgetPreferences.KEY_CHARGE_CYCLE_COUNT, 0)
        prefs.edit()
            .putBoolean(WidgetPreferences.KEY_IS_CHARGING, false)
            .putLong(WidgetPreferences.KEY_CHARGING_STARTED_AT, 0L)
            .putLong(WidgetPreferences.KEY_LAST_CHARGE, timestamp)
            .putLong(WidgetPreferences.KEY_LAST_CHARGE_DURATION, duration)
            .putInt(WidgetPreferences.KEY_CHARGE_CYCLE_COUNT, count + 1)
            .commit()
        BatteryIntelligence.finishSession(context)
    }
}
