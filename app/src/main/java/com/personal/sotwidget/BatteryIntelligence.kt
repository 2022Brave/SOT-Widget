package com.personal.sotwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.max

data class BatterySnapshot(val level: Int, val voltageMv: Int, val currentMa: Int?, val powerWatts: Float?, val temperatureC: Float?, val healthCode: Int, val cycleCount: Int, val chargeCounterUah: Int?, val isCharging: Boolean, val plugged: Int) {
    val healthLabel: String get() = when (healthCode) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Failure"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over-voltage"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Unknown issue"
        else -> "Unavailable"
    }
}

object BatteryIntelligence {
    private const val PREFS = "sot_battery_intelligence"
    private const val KEY_PEAK_EVER = "peak_power_ever_w"
    private const val KEY_PEAK_SESSION = "peak_power_session_w"
    private const val KEY_LAST_SESSION_PEAK = "last_session_peak_w"
    fun snapshot(context: Context): BatterySnapshot {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val raw = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val level = if (raw >= 0 && scale > 0) (raw * 100 / scale).coerceIn(0, 100) else -1
        val voltage = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val currentUa = try { manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) } catch (_: Exception) { Int.MIN_VALUE }
        val currentMa = if (currentUa == Int.MIN_VALUE || currentUa == 0) null else abs(currentUa / 1000)
        val power = if (voltage > 0 && currentMa != null) voltage / 1000f * currentMa / 1000f else null
        val tempRaw = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN) ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val cycle = sticky?.getIntExtra("android.os.extra.CYCLE_COUNT", -1) ?: -1
        val counter = try { manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) } catch (_: Exception) { Int.MIN_VALUE }
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL || plugged != 0
        return BatterySnapshot(level, voltage, currentMa, power, if (tempRaw >= 0) tempRaw / 10f else null, health, cycle, counter.takeIf { it != Int.MIN_VALUE && it >= 0 }, charging, plugged)
    }
    fun recordSample(context: Context): BatterySnapshot {
        val sample = snapshot(context); val watts = sample.powerWatts
        if (sample.isCharging && watts != null && watts.isFinite() && watts > 0f && watts < 150f) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ever = p.getFloat(KEY_PEAK_EVER, 0f)
            val session = p.getFloat(KEY_PEAK_SESSION, 0f)
            val nextEver = max(ever, watts)
            val nextSession = max(session, watts)
            if (nextEver > ever + 0.05f || nextSession > session + 0.05f) {
                p.edit().putFloat(KEY_PEAK_EVER, nextEver).putFloat(KEY_PEAK_SESSION, nextSession).apply()
            }
        }; return sample
    }
    fun beginSession(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY_PEAK_SESSION, 0f).apply(); recordSample(context) }
    fun finishSession(context: Context) { val p=context.getSharedPreferences(PREFS, Context.MODE_PRIVATE); p.edit().putFloat(KEY_LAST_SESSION_PEAK, p.getFloat(KEY_PEAK_SESSION, 0f)).apply(); recordSample(context) }
    fun peakEver(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_PEAK_EVER, 0f)
    fun peakThisSession(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_PEAK_SESSION, 0f)
    fun peakLastSession(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_LAST_SESSION_PEAK, 0f)
}