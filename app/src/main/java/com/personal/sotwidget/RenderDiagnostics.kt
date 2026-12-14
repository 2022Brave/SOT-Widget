package com.personal.sotwidget

import android.content.Context
import android.os.Debug
import android.os.PowerManager
import java.util.Locale

/** Opt-in in-process diagnostics: CPU-side draw elapsed time, not GPU/presentation FPS. */
object RenderDiagnostics {
    private fun prefs(c:Context)=c.getSharedPreferences("sot_render_diagnostics",Context.MODE_PRIVATE)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",false)
    fun setEnabled(c:Context,value:Boolean) { prefs(c).edit().putBoolean("enabled",value).apply() }
    data class Result(val draws:Int,val cadence:Double?,val meanMs:Double,val maxMs:Double,val gpuDraws:Int, val overBudget:Int=0) {
        fun describe():String=String.format(Locale.US,
            "%d animated draws · %s draw/s · mean %.2f ms · max %.2f ms · %d GPU-material draws · %d CPU draws over target budget",
            draws,cadence?.let { String.format(Locale.US,"%.1f",it) }?:"—",meanMs,maxMs,gpuDraws,overBudget)
    }
    class Counter {
        private var draws=0
        private var gpuDraws=0
        private var overBudget=0
        private var total=0L
        private var maximum=0L
        private var previous=0L
        private var intervalTotal=0L
        private var intervals=0
        fun record(start:Long,end:Long,gpu:Boolean,targetHz:Int=0) {
            if(end<start) return
            val elapsed=end-start
            if(targetHz>0 && elapsed>1_000_000_000L/targetHz) overBudget++
            draws++
            if(gpu) gpuDraws++
            total+=elapsed; maximum=maxOf(maximum,elapsed)
            val delta=start-previous
            if(previous>0 && delta in 1L..250_000_000L) {
                intervalTotal+=delta; intervals++
            }
            previous=start
        }
        fun pause() { previous=0L }
        fun result():Result?=if(draws==0) null else Result(draws,
            if(intervalTotal>0 && intervals>0) intervals*1_000_000_000.0/intervalTotal else null,
            total/1_000_000.0/draws,maximum/1_000_000.0,gpuDraws,overBudget)
    }
    fun deviceSnapshot(c:Context):String {
        val runtime=Runtime.getRuntime()
        val power=c.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermal=runCatching { power.currentThermalStatus }.getOrNull()
        val status=when(thermal) {
            PowerManager.THERMAL_STATUS_NONE -> "None reported"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Unavailable"
        }
        val heap=(runtime.totalMemory()-runtime.freeMemory())/1048576.0
        val pss=runCatching { Debug.getPss().takeIf { it>0 }?.div(1024.0) }.getOrNull()
        return String.format(Locale.US,"Android %d · thermal: %s · saver: %s\nManaged heap: %.1f MB · process PSS: %s",
            android.os.Build.VERSION.SDK_INT,status,if(power.isPowerSaveMode) "On" else "Off",heap,
            pss?.let { String.format(Locale.US,"%.1f MB",it) }?:"Unavailable")
    }
}
