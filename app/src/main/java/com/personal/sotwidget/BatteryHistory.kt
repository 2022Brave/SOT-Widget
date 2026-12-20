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
    val reportedSignedCurrentMa: Float? = null,
    val elapsedMs: Long? = null,
    val bootCount: Int? = null,
    val processToken: String? = null,
    val sequence: Long? = null,
    val segment: Long? = null
) {
    internal fun moment(): ChargeMoment? = elapsedMs?.takeIf { it >= 0L }?.let {
        ChargeMoment(timestamp, it, bootCount ?: -1, processToken.orEmpty())
    }
    val hasIntervalProvenance: Boolean get() =
        elapsedMs != null && sequence != null && segment != null && ((bootCount ?: -1) >= 0 || !processToken.isNullOrEmpty())

    // A missing legacy temperature was sometimes stored as zero. New samples
    // use a separate sentinel; a genuinely reported zero is then meaningful.
    val observedTemperatureC: Float? get() = temperatureC.takeIf {
        it.isFinite() && it in -30f..100f && (it != 0f || hasIntervalProvenance)
    }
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
    private const val KEY_LAST_ELAPSED = "last_elapsed"
    private const val KEY_LAST_BOOT = "last_boot"
    private const val KEY_LAST_PROCESS = "last_process"
    private const val KEY_SEQUENCE = "sequence"
    private const val KEY_SEGMENT = "segment"
    private const val KEY_BREAK_PENDING = "break_pending"
    private const val SAMPLE_INTERVAL_MS = 15L * 60L * 1000L
    private const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    private const val MAX_SAMPLES = 6000

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun markDiscontinuity(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_BREAK_PENDING, false)) p.edit().putBoolean(KEY_BREAK_PENDING, true).apply()
    }

    fun record(context: Context, snapshot: BatterySnapshot, now: Long = System.currentTimeMillis()) =
        recordAt(context, snapshot, ChargeSessionClock.now(context).copy(wallMs = now))

    @Synchronized
    internal fun recordAt(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment) {
        if (!snapshot.observationAvailable || snapshot.level !in 0..100) {
            markDiscontinuity(context)
            return
        }
        val p = prefs(context)
        val now = moment.wallMs
        val lastTime = p.getLong(KEY_LAST_SAMPLE_TIME, 0L)
        val previous = if (p.contains(KEY_LAST_ELAPSED)) ChargeMoment(lastTime,
            p.getLong(KEY_LAST_ELAPSED, -1L), p.getInt(KEY_LAST_BOOT, -1),
            p.getString(KEY_LAST_PROCESS, "").orEmpty()) else null
        val gap = previous?.let { BatteryHistoryIntervals.consistentElapsed(it, moment) }
        val discontinuity = p.getBoolean(KEY_BREAK_PENDING, false) || (lastTime > 0L && gap == null)
        val lastLevel = p.getInt(KEY_LAST_LEVEL, -1)
        val lastTemperature = p.getFloat(KEY_LAST_TEMPERATURE, -1f)
        val lastPlugged = p.getBoolean(KEY_LAST_PLUGGED, true)
        val plugged = snapshot.plugged != 0
        val stateChanged = lastPlugged != plugged ||
            p.getString(KEY_LAST_SOURCE, snapshot.source) != snapshot.source ||
            p.getInt(KEY_LAST_STATUS, snapshot.status) != snapshot.status
        val meaningfulChange = lastTime == 0L ||
            discontinuity || stateChanged ||
            abs(lastLevel - snapshot.level) >= 1 ||
            (snapshot.hasTemperature && lastTemperature in -30f..100f && abs(lastTemperature - snapshot.temperatureC) >= 1f)
        // This fast path runs on the live one-second tracker tick. Avoid parsing the
        // stored history unless a sample is actually due.
        if (!discontinuity && gap != null && gap < SAMPLE_INTERVAL_MS && !meaningfulChange) return

        // Limit high-frequency level/temperature changes; preserve boundaries.
        if (!discontinuity && gap != null && gap < 300_000L && !stateChanged) return
        val stored = parse(p.getString(KEY_SAMPLES, "[]"))
        val sequence = p.getLong(KEY_SEQUENCE, 0L) + 1L
        val segment = p.getLong(KEY_SEGMENT, 0L) + if (discontinuity) 1L else 0L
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
            reportedSignedCurrentMa = snapshot.signedCurrentMa,
            elapsedMs = moment.elapsedMs, bootCount = moment.bootCount, processToken = moment.process,
            sequence = sequence, segment = segment
        )
        // Keep capture order through wall-clock changes. Only prune by age when
        // elapsed age is proven; otherwise the existing sample cap bounds history.
        val retained = (stored.filter {
            val age = it.moment()?.let { previousMoment -> moment.elapsedSince(previousMoment) }
            age == null || age <= RETENTION_MS
        } + sample).takeLast(MAX_SAMPLES)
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
                item.elapsedMs?.let { put("elapsed", it) }
                item.bootCount?.let { put("boot", it) }
                item.processToken?.let { put("process", it) }
                item.sequence?.let { put("seq", it) }
                item.segment?.let { put("segment", it) }
            })
        }
        p.edit()
            .putString(KEY_SAMPLES, array.toString())
            .putLong(KEY_LAST_SAMPLE_TIME, now)
            .putLong(KEY_LAST_ELAPSED, moment.elapsedMs)
            .putInt(KEY_LAST_BOOT, moment.bootCount)
            .putString(KEY_LAST_PROCESS, moment.process)
            .putLong(KEY_SEQUENCE, sequence)
            .putLong(KEY_SEGMENT, segment)
            .remove(KEY_BREAK_PENDING)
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
                temperatureC = item.optDouble("temp", Double.NaN).toFloat(),
                voltageV = item.optDouble("voltage", 0.0).toFloat(),
                currentMa = item.optDouble("current", 0.0).toFloat(),
                powerW = item.optDouble("power", 0.0).toFloat(),
                plugged = item.optBoolean("plugged", false),
                source = item.optString("source", "Unknown"),
                currentAvailable = item.optBoolean("currentAvailable", false),
                activelyCharging = item.optBoolean("activelyCharging", false),
                chargeCounterUah = item.optInt("counterUah", -1).takeIf { it > 0 },
                reportedSignedCurrentMa = item.optDouble("signedCurrentMa", Double.NaN).toFloat().takeIf { it.isFinite() },
                elapsedMs = item.optLong("elapsed", -1L).takeIf { it >= 0L },
                bootCount = item.optInt("boot", -1).takeIf { item.has("boot") },
                processToken = item.optString("process", "").takeIf { it.isNotEmpty() },
                sequence = item.optLong("seq", -1L).takeIf { it > 0L },
                segment = item.optLong("segment", -1L).takeIf { it >= 0L }
            )
        }
    }
}
