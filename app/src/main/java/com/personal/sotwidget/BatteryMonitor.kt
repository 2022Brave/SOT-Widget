package com.personal.sotwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs

data class BatterySnapshot(
    val level: Int,
    val plugged: Int,
    val status: Int,
    val voltageMv: Int,
    val currentUa: Int,
    val temperatureC: Float,
    val health: Int,
    val cycleCount: Int,
    val chargeCounterUah: Int,
    val source: String,
    val observationAvailable: Boolean = true
) {
    // Preserve Android's documented units; do not guess OEM-specific unit scaling.
    val hasVoltage: Boolean get() = voltageMv in 2000..20000
    val hasCurrent: Boolean get() = currentUa != -1 && currentUa != Int.MIN_VALUE && abs(currentUa.toLong()) <= 30_000_000L
    val remainingChargeUah: Int? get() = chargeCounterUah.takeIf { it > 0 }
    val hasTemperature: Boolean get() = temperatureC.isFinite() && temperatureC in -30f..100f
    val hasPower: Boolean get() = hasVoltage && hasCurrent
    // Charging power requires positive net battery current, not absolute discharge current.
    // Zero or negative samples can be valid electrical readings but are not charging peaks.
    val chargingPowerW: Float? get() = if (observationAvailable && plugged != 0 &&
        status == BatteryManager.BATTERY_STATUS_CHARGING && hasPower && currentUa > 0) powerW else null
    val signedCurrentMa: Float? get() = if (hasCurrent) currentUa / 1000f else null
    val currentMa: Float get() = if (!hasCurrent) 0f else abs(currentUa.toLong()).toFloat() / 1000f
    val voltageV: Float get() = if (hasVoltage) voltageMv / 1000f else 0f
    val powerW: Float get() = if (!hasPower) 0f
        else abs(currentUa.toLong()).toFloat() * voltageMv.toFloat() / 1_000_000_000f
}

object BatteryMonitor {
    fun read(context: Context): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val temperature = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val current = safeProperty(manager, BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val counter = safeProperty(manager, BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val cycles = if (android.os.Build.VERSION.SDK_INT >= 34) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) ?: -1
        } else -1
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (plugged != 0) "Dock / other" else "On battery"
        }
        return BatterySnapshot(
            if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1,
            plugged, status, voltage, current, if (temperature == Int.MIN_VALUE) -273.15f else temperature / 10f, health, cycles, counter, source,
            intent?.hasExtra(BatteryManager.EXTRA_PLUGGED) == true && intent?.hasExtra(BatteryManager.EXTRA_STATUS) == true
        )
    }

    /** User-requested raw diagnostic. No guessed OEM unit conversions. */
    fun sensorReport(context: Context): String {
        val intent=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val manager=context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        fun rawProperty(property:Int):Int?=runCatching { manager.getIntProperty(property) }.getOrNull()
        fun rawExtra(name:String):Int?=intent?.takeIf { it.hasExtra(name) }?.getIntExtra(name,Int.MIN_VALUE)
        fun line(name:String,value:Int?,unit:String)=name+": "+(value?.toString() ?: "not returned")+" "+unit
        return listOf(
            "SOT Widget battery sensor report",
            "Device: "+android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL,
            "Android API: "+android.os.Build.VERSION.SDK_INT,
            line("Raw battery level",rawExtra(BatteryManager.EXTRA_LEVEL),""),
            line("Raw battery scale",rawExtra(BatteryManager.EXTRA_SCALE),""),
            line("Raw plugged flag",rawExtra(BatteryManager.EXTRA_PLUGGED),""),
            line("Raw charging status",rawExtra(BatteryManager.EXTRA_STATUS),""),
            line("Raw EXTRA_VOLTAGE",rawExtra(BatteryManager.EXTRA_VOLTAGE),"mV (documented)"),
            line("Raw CURRENT_NOW",rawProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),"µA (documented)"),
            line("Raw CURRENT_AVERAGE",rawProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE),"µA (documented)"),
            line("Raw CHARGE_COUNTER",rawProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),"µAh (documented)"),
            "Raw ENERGY_COUNTER: " + (runCatching { manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) }.getOrNull()?.toString() ?: "not returned") + " nWh (remaining energy, not charger wattage)",
            line("Raw temperature",rawExtra(BatteryManager.EXTRA_TEMPERATURE),"0.1 °C"),
            "Int.MIN_VALUE can indicate an unsupported property. No alternate unit scaling is assumed."
        ).joinToString("\n")
    }
    private fun safeProperty(manager: BatteryManager, property: Int): Int = try {
        manager.getIntProperty(property).takeIf { it != Int.MIN_VALUE } ?: -1
    } catch (_: Exception) { -1 }

    fun healthLabel(value: Int): String = when (value) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Battery failure"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over-voltage"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Hardware-reported issue"
        BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
        // Some newer Android 17 vendor HALs expose these AIDL health values directly.
        8 -> "Fair"
        11 -> "Not available"
        12 -> "Inconsistent"
        else -> "Not reported by device"
    }
}
