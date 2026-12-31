package com.personal.sotwidget

import android.content.Context
import android.os.BatteryManager

enum class ChargingStyle(val label: String) {
    WIDGET_PULSE("Widget Pulse"), SUPERCAR_HMI("Supercar HMI"), LIQUID_ENERGY("Liquid Energy"),
    CRYSTAL_CHARGE("Crystal Charge"), PRISM_FLOW("Prism Flow"), LIQUID_CORE("Liquid Core")
}
enum class ChargingState { UNPLUGGED, CONNECTED, CHARGING, FULL }
data class ChargingReading(val level: Int, val state: ChargingState, val watts: Float?, val source: String,
                           val observationAvailable: Boolean = true, val statusKnown: Boolean = true) {
    val levelText get() = if (level in 0..100) "${level}%" else "—"
    val stateText get() = if (!observationAvailable) "Charge state unavailable" else when (state) {
        ChargingState.UNPLUGGED -> "On battery"
        ChargingState.CONNECTED -> if (statusKnown) "Connected · idle" else "Connected · status unknown"
        ChargingState.CHARGING -> "Charging · $source"
        ChargingState.FULL -> "Fully charged"
    }
    val powerText get() = when {
        !observationAvailable || state != ChargingState.CHARGING -> stateText
        watts == null -> "Power not reported"
        else -> String.format(java.util.Locale.US, "≈%.1f W", watts)
    }
    companion object {
        fun from(b: BatterySnapshot): ChargingReading {
            val state = when {
                !b.observationAvailable || b.plugged == 0 -> ChargingState.UNPLUGGED
                b.status == BatteryManager.BATTERY_STATUS_FULL -> ChargingState.FULL
                b.status == BatteryManager.BATTERY_STATUS_CHARGING -> ChargingState.CHARGING
                else -> ChargingState.CONNECTED
            }
            return ChargingReading(b.level, state, b.chargingPowerW, if (b.observationAvailable) b.source else "Unavailable", b.observationAvailable, BatteryObservation.statusKnown(b.status))
        }
    }
}
object ChargingExperience {
    private fun prefs(c: Context) = c.getSharedPreferences("sot_charging_experience", Context.MODE_PRIVATE)
    fun style(c: Context) = ChargingStyle.values().firstOrNull { it.name == prefs(c).getString("style", "") } ?: ChargingStyle.WIDGET_PULSE
    fun setStyle(c: Context, style: ChargingStyle) { prefs(c).edit().putString("style", style.name).apply() }
    fun soundEnabled(c: Context) = prefs(c).getBoolean("sounds", false)
    fun setSoundEnabled(c: Context, value: Boolean) { prefs(c).edit().putBoolean("sounds", value).apply() }
    fun soundVolume(c: Context) = prefs(c).getInt("sound_volume",45).coerceIn(0,100)
    fun setSoundVolume(c: Context, value: Int) { prefs(c).edit().putInt("sound_volume",value.coerceIn(0,100)).apply() }
    fun styleSounds(c: Context) = prefs(c).getBoolean("style_sounds",true)
    fun setStyleSounds(c: Context, enabled: Boolean) { prefs(c).edit().putBoolean("style_sounds",enabled).apply() }
    fun hapticsEnabled(c: Context) = prefs(c).getBoolean("charge_haptics",false)
    fun setHapticsEnabled(c: Context, enabled: Boolean) { prefs(c).edit().putBoolean("charge_haptics",enabled).apply() }
}
enum class ChargingEvent { CONNECTED, STARTED, FULL, PREVIEW }
/** Never chime for the initial sticky battery broadcast or repeated readings. */
class ChargingEvents {
    private var previous: ChargingState? = null
    fun reset(b: BatterySnapshot) { previous = if (b.observationAvailable && (b.plugged == 0 || BatteryObservation.statusKnown(b.status))) ChargingReading.from(b).state else null }
    fun update(b: BatterySnapshot): ChargingEvent? {
        if(!b.observationAvailable || (b.plugged != 0 && !BatteryObservation.statusKnown(b.status))) return null
        val next = ChargingReading.from(b).state
        val old = previous
        previous = next
        if (old == null || old == next || next == ChargingState.UNPLUGGED) return null
        return when {
            next == ChargingState.FULL -> ChargingEvent.FULL
            next == ChargingState.CHARGING -> ChargingEvent.STARTED
            old == ChargingState.UNPLUGGED -> ChargingEvent.CONNECTED
            else -> null
        }
    }
}
