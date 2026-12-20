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
    val source: String,
    val currentAvailable: Boolean = false,
    val activelyCharging: Boolean = false,
    val chargeCounterUah: Int? = null,
    val reportedSignedCurrentMa: Float? = null
) {
    // Older builds recorded absolute current and cannot prove positive net charging.
    // Require signed evidence and agreement with the stored power in documented units.
    val validatedChargingPowerW: Float? get() {
        val current = reportedSignedCurrentMa ?: return null
        if (!plugged || !activelyCharging || !currentAvailable ||
            !current.isFinite() || current <= 0f || current > 30_000f ||
            voltageV !in 2f..20f || !powerW.isFinite() || powerW <= 0f) return null
        val expected = voltageV * current / 1000f
        return powerW.takeIf { abs(it - expected) <= maxOf(0.001f, expected * 0.01f) }
    }
    val unverifiedRecordedPowerW: Float? get() =
        powerW.takeIf { validatedChargingPowerW == null && it.isFinite() && it > 0f }
}

object BatteryHistory {
    private const val PREFS = "sot_widget_battery_history"
    private const val KEY_SAMPLES = "samples"
    private const val KEY_LAST_SAMPLE_TIME = "last_sample_time"
    private const val KEY_LAST_LEVEL = "last_level"
    private const val KEY_LAST_TEMPERATURE = "last_temperature"
    private const val KEY_LAST_PLUGGED = "last_plugged"
    private const val KEY_LAST_SOURCE = "last_source"
    private const val KEY_LAST_STATUS = "last_status"
    private const val SAMPLE_INTERVAL_MS = 15L * 60L * 1000L
    private const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    private const val MAX_SAMPLES = 6000

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun record(context: Context, snapshot: BatterySnapshot, now: Long = System.currentTimeMillis()) {
        if (!snapshot.observationAvailable || snapshot.level !in 0..100) return
        val p = prefs(context)
        val lastTime = p.getLong(KEY_LAST_SAMPLE_TIME, 0L)
        val lastLevel = p.getInt(KEY_LAST_LEVEL, -1)
        val lastTemperature = p.getFloat(KEY_LAST_TEMPERATURE, -1f)
        val lastPlugged = p.getBoolean(KEY_LAST_PLUGGED, true)
        val plugged = snapshot.plugged != 0
        val stateChanged = lastPlugged != plugged ||
            p.getString(KEY_LAST_SOURCE, snapshot.source) != snapshot.source ||
            p.getInt(KEY_LAST_STATUS, snapshot.status) != snapshot.status
        val meaningfulChange = lastTime == 0L ||
            stateChanged ||
            abs(lastLevel - snapshot.level) >= 1 ||
            (snapshot.hasTemperature && lastTemperature in -30f..100f && abs(lastTemperature - snapshot.temperatureC) >= 1f)
        // This fast path runs on the live one-second tracker tick. Avoid parsing the
        // stored history unless a sample is actually due.
        if (lastTime > 0L && now - lastTime in 0L until SAMPLE_INTERVAL_MS && !meaningfulChange) return

        // Limit high-frequency level/temperature changes; preserve plug transitions.
        if (lastTime > 0L && now - lastTime in 0L..299_999L && !stateChanged) return
        val stored = parse(p.getString(KEY_SAMPLES, "[]"))
        val sample = BatteryHistorySample(
            timestamp = now,
            level = snapshot.level,
            temperatureC = if (snapshot.hasTemperature) snapshot.temperatureC else -273.15f,
            voltageV = snapshot.voltageV,
            currentMa = snapshot.currentMa,
            powerW = snapshot.chargingPowerW ?: 0f,
            plugged = plugged,
            source = snapshot.source,
            currentAvailable = snapshot.chargingPowerW != null,
            activelyCharging = snapshot.status == android.os.BatteryManager.BATTERY_STATUS_CHARGING,
            chargeCounterUah = snapshot.remainingChargeUah,
            reportedSignedCurrentMa = snapshot.signedCurrentMa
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
                put("temp", if (item.temperatureC.isFinite()) item.temperatureC.toDouble() else -273.15)
                put("voltage", item.voltageV.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("current", item.currentMa.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("power", item.powerW.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("plugged", item.plugged)
                put("source", item.source)
                put("currentAvailable", item.currentAvailable)
                put("activelyCharging", item.activelyCharging)
                item.chargeCounterUah?.let { put("counterUah", it) }
                item.reportedSignedCurrentMa?.let { put("signedCurrentMa", it.toDouble()) }
            })
        }
        p.edit()
            .putString(KEY_SAMPLES, array.toString())
            .putLong(KEY_LAST_SAMPLE_TIME, now)
            .putInt(KEY_LAST_LEVEL, snapshot.level)
            .putFloat(KEY_LAST_TEMPERATURE, snapshot.temperatureC)
            .putBoolean(KEY_LAST_PLUGGED, plugged)
            .putString(KEY_LAST_SOURCE, snapshot.source)
            .putInt(KEY_LAST_STATUS, snapshot.status)
            .apply()
    }

    fun samples(context: Context, days: Int = 7): List<BatteryHistorySample> {
        val now = System.currentTimeMillis()
        val cutoff = now - days.coerceIn(1, 30) * 24L * 60L * 60L * 1000L
        // A wall-clock rollback must not make future-dated old records appear
        // as observations in the current window. Keep them persisted.
        return parse(prefs(context).getString(KEY_SAMPLES, "[]"))
            .filter { it.timestamp in cutoff..now }
            .sortedBy { it.timestamp }
    }

    fun samplesBetween(context: Context, start: Long, end: Long): List<BatteryHistorySample> =
        parse(prefs(context).getString(KEY_SAMPLES, "[]")).filter { it.timestamp >= start && it.timestamp < end }.sortedBy { it.timestamp }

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
                source = item.optString("source", "Unknown"),
                currentAvailable = item.optBoolean("currentAvailable", false),
                activelyCharging = item.optBoolean("activelyCharging", false),
                chargeCounterUah = item.optInt("counterUah", -1).takeIf { it > 0 },
                reportedSignedCurrentMa = item.optDouble("signedCurrentMa", Double.NaN).toFloat().takeIf { it.isFinite() }
            )
        }
    }
}
