package com.personal.sotwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class BatteryHistorySample(
    val timestamp: Long,
    val level: Int,
    val temperatureC: Float,
    val voltageV: Float,
    val currentMa: Float,
    val powerW: Float,
    val plugged: Boolean,
    val source: String
)

object BatteryHistory {
    private const val PREFS = "sot_widget_battery_history"
    private const val KEY_SAMPLES = "samples"
    private const val SAMPLE_INTERVAL_MS = 15L * 60L * 1000L
    private const val RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_SAMPLES = 800

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun record(context: Context, snapshot: BatterySnapshot, now: Long = System.currentTimeMillis()) {
        if (snapshot.level !in 0..100) return
        val stored = parse(prefs(context).getString(KEY_SAMPLES, "[]"))
        val last = stored.lastOrNull()
        val plugged = snapshot.plugged != 0
        val meaningfulChange = last == null ||
            last.plugged != plugged ||
            abs(last.level - snapshot.level) >= 1 ||
            abs(last.temperatureC - snapshot.temperatureC) >= 1f
        if (last != null && now - last.timestamp < SAMPLE_INTERVAL_MS && !meaningfulChange) return

        val sample = BatteryHistorySample(
            timestamp = now,
            level = snapshot.level,
            temperatureC = snapshot.temperatureC,
            voltageV = snapshot.voltageV,
            currentMa = snapshot.currentMa,
            powerW = snapshot.powerW,
            plugged = plugged,
            source = snapshot.source
        )
        val cutoff = now - RETENTION_MS
        val retained = (stored.filter { it.timestamp >= cutoff } + sample)
            .sortedBy { it.timestamp }
            .takeLast(MAX_SAMPLES)
        val array = JSONArray()
        retained.forEach { item ->
            array.put(JSONObject().apply {
                put("time", item.timestamp)
                put("level", item.level)
                put("temp", item.temperatureC.toDouble())
                put("voltage", item.voltageV.toDouble())
                put("current", item.currentMa.toDouble())
                put("power", item.powerW.toDouble())
                put("plugged", item.plugged)
                put("source", item.source)
            })
        }
        prefs(context).edit().putString(KEY_SAMPLES, array.toString()).apply()
    }

    fun samples(context: Context, days: Int = 7): List<BatteryHistorySample> {
        val cutoff = System.currentTimeMillis() - days.coerceIn(1, 30) * 24L * 60L * 60L * 1000L
        return parse(prefs(context).getString(KEY_SAMPLES, "[]"))
            .filter { it.timestamp >= cutoff }
            .sortedBy { it.timestamp }
    }

    private fun parse(raw: String?): List<BatteryHistorySample> {
        val array = try { JSONArray(raw ?: "[]") } catch (_: Exception) { JSONArray() }
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val time = item.optLong("time", 0L)
            val level = item.optInt("level", -1)
            if (time <= 0L || level !in 0..100) return@mapNotNull null
            BatteryHistorySample(
                timestamp = time,
                level = level,
                temperatureC = item.optDouble("temp", 0.0).toFloat(),
                voltageV = item.optDouble("voltage", 0.0).toFloat(),
                currentMa = item.optDouble("current", 0.0).toFloat(),
                powerW = item.optDouble("power", 0.0).toFloat(),
                plugged = item.optBoolean("plugged", false),
                source = item.optString("source", "Unknown")
            )
        }
    }
}
