package com.personal.sotwidget

import android.content.Context
import android.os.PowerManager
import kotlin.math.roundToInt

/** Frame budget for continuous charging art, independent of the OS display-rate request. */
object ChargingFramePolicy {
    enum class Mode(val label:String) {
        EFFICIENT("Efficiency · up to 30 fps"),
        BALANCED("Balanced · up to 60 fps"),
        DISPLAY("Display-rate motion · up to 144 fps")
    }
    private fun prefs(context: Context) = context.getSharedPreferences("sot_charging_render",Context.MODE_PRIVATE)
    fun mode(context: Context) = Mode.values().firstOrNull { it.name==prefs(context).getString("mode",null) } ?: Mode.BALANCED
    fun setMode(context: Context,mode: Mode) { prefs(context).edit().putString("mode",mode.name).apply() }
    internal fun targetHz(showcase:Boolean,mode:Mode,refresh:Float,thermal:Int,saver:Boolean,motion:Boolean):Int {
        if(saver || !motion || thermal>=PowerManager.THERMAL_STATUS_SEVERE) return 0
        val display = if(refresh.isFinite() && refresh>0f) refresh.roundToInt().coerceIn(1,144) else 60
        val cap = when {
            thermal>=PowerManager.THERMAL_STATUS_MODERATE -> 24
            !showcase || mode==Mode.EFFICIENT -> 30
            mode==Mode.BALANCED -> 60
            else -> 144
        }
        return minOf(display,cap)
    }
    internal fun intervalMs(hz:Int):Long = if(hz<=0) 1000L else (1000L+hz-1)/hz
}
