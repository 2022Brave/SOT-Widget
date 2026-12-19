package com.personal.sotwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ChargeSession(
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val startLevel: Int,
    val endLevel: Int,
    val peakWatts: Float,
    val charger: String,
    val startCounterUah: Int? = null,
    val endCounterUah: Int? = null
) {
    val chargeGainMah: Double? get() = ObservedChargeProgress.counterGainMah(startCounterUah, endCounterUah)
    val observedRate: Double? get() = ObservedChargeProgress.rate(startLevel, endLevel, durationMs)
}

object ChargeTracker {
    private const val PREFS = "sot_widget_charging"
    private const val KEY_SESSION_START = "session_start"
    private const val KEY_START_LEVEL = "session_start_level"
    private const val KEY_START_COUNTER = "session_start_counter_uah"
    private const val KEY_SESSION_SOURCE = "session_source"
    private const val KEY_SESSION_PEAK = "session_peak_w"
    private const val KEY_LAST_SESSION_PEAK = "last_session_peak_w"
    private const val KEY_SESSION_CHARGER = "session_charger"
    private const val KEY_PEAK_EVER = "peak_w_ever"
    private const val KEY_PEAK_CHARGER = "peak_charger"
    private const val KEY_SESSION_COUNT = "session_count"
    private const val KEY_SESSIONS = "sessions"
    private const val KEY_PROFILES = "charger_profiles"
    private const val KEY_CYCLE_LAST_LEVEL = "cycle_last_level"
    private const val KEY_CYCLE_LAST_TIME = "cycle_last_time"
    private const val KEY_CYCLE_LAST_PLUGGED = "cycle_last_plugged"
    private const val KEY_CYCLE_DISCHARGED_PERCENT = "cycle_discharged_percent"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun syncChargingState(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        // sample already reconciles charging boundaries and records the cycle baseline.
        sample(context, snapshot)
    }

    @Synchronized
    fun onPowerConnected(context: Context) {
        val snapshot = BatteryMonitor.read(context)
        // The connection broadcast can precede the updated battery sticky intent.
        // Let sample() start a session only after observing a charging state.
        sample(context, snapshot)
        WidgetUpdater.refresh(context)
    }

    @Synchronized
    fun onPowerDisconnected(context: Context) {
        val snapshot = BatteryMonitor.read(context)
        if (isChargingSessionActive(context)) finishSession(context, snapshot.level, snapshot.remainingChargeUah)
        else WidgetUpdater.refresh(context)
    }

    @Synchronized
    fun sample(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        if (!snapshot.observationAvailable) return
        recordCycleSample(context, snapshot)
        val p = prefs(context)
        if (endsSession(snapshot)) {
            if (p.getLong(KEY_SESSION_START, 0L) > 0L) finishSession(context, snapshot.level, snapshot.remainingChargeUah)
            return
        }
        // A connected-but-idle/unknown sample may be an OEM charging pause.
        // Keep the session, but do not start one or accrue a power peak without
        // an explicit charging status.
        if (p.getLong(KEY_SESSION_START, 0L) > 0L) {
            val previousSource = p.getString(KEY_SESSION_SOURCE, null)
                ?: p.getString(KEY_SESSION_CHARGER, snapshot.source)?.substringBefore(" · ")
                ?: snapshot.source
            val source = ObservedChargeProgress.mergeSource(previousSource, snapshot.source)
            if (source != previousSource) {
                p.edit().putString(KEY_SESSION_SOURCE, source)
                    .putString(KEY_SESSION_CHARGER, source + " · " + powerBand(p.getFloat(KEY_SESSION_PEAK, 0f))).apply()
            }
        }
        if (!isActivelyCharging(snapshot)) return
        if (p.getLong(KEY_SESSION_START, 0L) == 0L) beginSession(context, snapshot)
        val watts = snapshot.chargingPowerW ?: return
        val currentPeak = p.getFloat(KEY_SESSION_PEAK, 0f)
        if (watts > currentPeak) {
            val fingerprint = (p.getString(KEY_SESSION_SOURCE, snapshot.source) ?: snapshot.source) + " · " + powerBand(watts)
            p.edit().putFloat(KEY_SESSION_PEAK, watts).putString(KEY_SESSION_CHARGER, fingerprint).apply()
        }
        if (watts > p.getFloat(KEY_PEAK_EVER, 0f)) {
            p.edit().putFloat(KEY_PEAK_EVER, watts)
                .putString(KEY_PEAK_CHARGER, chargerFingerprint(snapshot, watts))
                .apply()
        }
    }

    internal fun isActivelyCharging(snapshot: BatterySnapshot): Boolean =
        snapshot.observationAvailable && snapshot.plugged != 0 && snapshot.status == android.os.BatteryManager.BATTERY_STATUS_CHARGING

    internal fun endsSession(snapshot: BatterySnapshot): Boolean =
        snapshot.observationAvailable && (snapshot.plugged == 0 || snapshot.status == android.os.BatteryManager.BATTERY_STATUS_FULL)

    private fun beginSession(context: Context, snapshot: BatterySnapshot) {
        val p = prefs(context)
        p.edit()
            .putLong(KEY_SESSION_START, System.currentTimeMillis())
            .putInt(KEY_START_LEVEL, snapshot.level)
            .putInt(KEY_START_COUNTER, snapshot.remainingChargeUah ?: -1)
            .putString(KEY_SESSION_SOURCE, snapshot.source)
            .putFloat(KEY_SESSION_PEAK, snapshot.chargingPowerW ?: 0f)
            .putString(KEY_SESSION_CHARGER, chargerFingerprint(snapshot, snapshot.chargingPowerW ?: 0f))
            .apply()
    }

    private fun finishSession(context: Context, endLevel: Int, endCounterUah: Int?) {
        val p = prefs(context)
        val start = p.getLong(KEY_SESSION_START, 0L)
        if (start == 0L) return
        val ended = System.currentTimeMillis()
        val peak = p.getFloat(KEY_SESSION_PEAK, 0f)
        val charger = p.getString(KEY_SESSION_CHARGER, "Unknown charger") ?: "Unknown charger"
        val session = JSONObject().apply {
            put("started", start)
            put("ended", ended)
            put("duration", (ended - start).coerceAtLeast(0L))
            put("startLevel", p.getInt(KEY_START_LEVEL, -1))
            put("endLevel", endLevel)
            p.getInt(KEY_START_COUNTER, -1).takeIf { it > 0 }?.let { put("startCounterUah", it) }
            endCounterUah?.let { put("endCounterUah", it) }
            put("peakW", peak.toDouble())
            put("charger", charger)
        }
        val old = try { JSONArray(p.getString(KEY_SESSIONS, "[]")) } catch (_: Exception) { JSONArray() }
        val updated = JSONArray()
        updated.put(session)
        for (i in 0 until old.length().coerceAtMost(299)) {
            val item = old.optJSONObject(i)
            if (item != null) updated.put(item)
        }
        val profiles = try { JSONObject(p.getString(KEY_PROFILES, "{}")) } catch (_: Exception) { JSONObject() }
        val profile = profiles.optJSONObject(charger) ?: JSONObject()
        profile.put("count", profile.optInt("count", 0) + 1)
        profile.put("peakW", maxOf(profile.optDouble("peakW", 0.0), peak.toDouble()))
        profiles.put(charger, profile)
        p.edit()
            .putString(KEY_SESSIONS, updated.toString())
            .putString(KEY_PROFILES, profiles.toString())
            .putInt(KEY_SESSION_COUNT, p.getInt(KEY_SESSION_COUNT, 0) + 1)
            .putFloat(KEY_LAST_SESSION_PEAK, peak)
            .remove(KEY_SESSION_START)
            .remove(KEY_START_LEVEL)
            .remove(KEY_START_COUNTER)
            .remove(KEY_SESSION_SOURCE)
            .remove(KEY_SESSION_PEAK)
            .remove(KEY_SESSION_CHARGER)
            .apply()
        // "Since last charge" starts when charging stops, not when a full battery is reached.
        WidgetPreferences.setLastFullCharge(context, ended)
        WidgetUpdater.refresh(context)
    }

    internal fun powerBand(peakWatts:Float):String = when {
        !peakWatts.isFinite() || peakWatts<=0f -> "power not reported"
        peakWatts>=50f -> "50W+"
        peakWatts>=30f -> "30–49W"
        peakWatts>=18f -> "18–29W"
        peakWatts>=10f -> "10–17W"
        peakWatts>=5f -> "5–9W"
        else -> "low-power"
    }
    private fun chargerFingerprint(snapshot: BatterySnapshot, peakWatts: Float = 0f): String =
        snapshot.source+" · "+powerBand(peakWatts)
    internal fun profileLabel(label:String,peakWatts:Float):String =
        if(!peakWatts.isFinite() || peakWatts<=0f) label.substringBefore(" · ")+" · power not reported" else label


    /**
     * Tracks cumulative percentage points discharged while unplugged.
     * 100 percentage points of discharge = one estimated equivalent full cycle.
     * Sampling is best-effort and deliberately kept separate from the hardware count.
     */
    @Synchronized
    fun recordCycleSample(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        if (!snapshot.observationAvailable || snapshot.level !in 0..100) return
        // Sampled from existing battery/charging events and the 15-minute worker.
        // BatteryHistory internally rate-limits writes and retains up to thirty days.
        BatteryHistory.record(context, snapshot)
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val previousLevel = p.getInt(KEY_CYCLE_LAST_LEVEL, -1)
        val previousTime = p.getLong(KEY_CYCLE_LAST_TIME, 0L)
        val wasPlugged = p.getBoolean(KEY_CYCLE_LAST_PLUGGED, true)
        val isPlugged = snapshot.plugged != 0

        if (!isPlugged && !wasPlugged && previousLevel in 0..100 &&
            previousTime > 0L && now > previousTime && now - previousTime <= 24L * 60L * 60L * 1000L) {
            val discharged = (previousLevel - snapshot.level).coerceAtLeast(0)
            if (discharged > 0) {
                val total = p.getFloat(KEY_CYCLE_DISCHARGED_PERCENT, 0f) + discharged.toFloat()
                p.edit().putFloat(KEY_CYCLE_DISCHARGED_PERCENT, total).apply()
            }
        }

        // Preserve discharge accounting while avoiding writes for unchanged readings.
        if (previousLevel == snapshot.level && wasPlugged == isPlugged &&
            previousTime > 0L && now >= previousTime && now - previousTime < 60_000L) return
        // A plugged sample resets the discharge baseline. The first unplugged sample
        // establishes a fresh baseline, so charging gains are never counted as discharge.
        p.edit()
            .putInt(KEY_CYCLE_LAST_LEVEL, snapshot.level)
            .putLong(KEY_CYCLE_LAST_TIME, now)
            .putBoolean(KEY_CYCLE_LAST_PLUGGED, isPlugged)
            .apply()
    }

    fun estimatedEquivalentCycles(context: Context): Float =
        prefs(context).getFloat(KEY_CYCLE_DISCHARGED_PERCENT, 0f).coerceAtLeast(0f) / 100f

    fun estimatedDischargedPercent(context: Context): Float =
        prefs(context).getFloat(KEY_CYCLE_DISCHARGED_PERCENT, 0f).coerceAtLeast(0f)

    fun isChargingSessionActive(context: Context): Boolean = prefs(context).getLong(KEY_SESSION_START, 0L) > 0L
    fun sessionStart(context: Context): Long = prefs(context).getLong(KEY_SESSION_START, 0L)
    fun currentSessionPeak(context: Context): Float {
        val p = prefs(context)
        return if (p.getLong(KEY_SESSION_START, 0L) > 0L) p.getFloat(KEY_SESSION_PEAK, 0f)
        else p.getFloat(KEY_LAST_SESSION_PEAK, 0f)
    }
    fun peakEver(context: Context): Float = prefs(context).getFloat(KEY_PEAK_EVER, 0f).takeIf { it.isFinite() && it > 0f } ?: 0f
    fun peakCharger(context: Context): String = if (peakEver(context) > 0f)
        prefs(context).getString(KEY_PEAK_CHARGER, "Not recorded") ?: "Not recorded" else "Not recorded"
    fun sessionGain(context: Context, level: Int): Int? {
        val p = prefs(context)
        val start = p.getInt(KEY_START_LEVEL, -1)
        return if (p.getLong(KEY_SESSION_START, 0L) > 0 && start in 0..100 && level in 0..100) level - start else null
    }
    fun sessionChargeGainMah(context: Context, snapshot: BatterySnapshot): Double? {
        val p = prefs(context)
        if (!snapshot.observationAvailable || p.getLong(KEY_SESSION_START, 0L) <= 0L) return null
        return ObservedChargeProgress.counterGainMah(p.getInt(KEY_START_COUNTER, -1), snapshot.remainingChargeUah)
    }
    fun sessionObservedRate(context: Context, snapshot: BatterySnapshot, now: Long = System.currentTimeMillis()): Double? {
        val p = prefs(context)
        val start = p.getLong(KEY_SESSION_START, 0L)
        if (!snapshot.observationAvailable || start <= 0L || now < start) return null
        return ObservedChargeProgress.rate(p.getInt(KEY_START_LEVEL, -1), snapshot.level, now - start)
    }
    fun sessionCount(context: Context): Int = prefs(context).getInt(KEY_SESSION_COUNT, 0)
    fun lastChargeEndedAt(context: Context): Long = WidgetPreferences.lastFullCharge(context)

    fun sessions(context: Context): List<ChargeSession> {
        val array = try { JSONArray(prefs(context).getString(KEY_SESSIONS, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            ChargeSession(o.optLong("started"), o.optLong("ended"), o.optLong("duration"),
                o.optInt("startLevel", -1), o.optInt("endLevel", -1),
                o.optDouble("peakW", 0.0).toFloat().takeIf { it.isFinite() && it > 0f } ?: 0f,
                profileLabel(o.optString("charger", "Unknown charger"), o.optDouble("peakW", 0.0).toFloat()),
                o.optInt("startCounterUah", -1).takeIf { it > 0 }, o.optInt("endCounterUah", -1).takeIf { it > 0 })
        }
    }

    fun chargerProfiles(context: Context): List<Pair<String, Pair<Int, Float>>> {
        val obj = try { JSONObject(prefs(context).getString(KEY_PROFILES, "{}")) } catch (_: Exception) { JSONObject() }
        val result = mutableListOf<Pair<String, Pair<Int, Float>>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optJSONObject(key) ?: continue
            result.add(key to (value.optInt("count") to value.optDouble("peakW").toFloat()))
        }
        // Normalize legacy zero/invalid-power profiles on read without deleting sessions.
        return result.groupBy { profileLabel(it.first, it.second.second) }.map { (label, rows) ->
            label to (rows.sumOf { it.second.first } to
                (rows.map { it.second.second }.filter { it.isFinite() && it > 0f }.maxOrNull() ?: 0f))
        }.sortedByDescending { it.second.second }
    }

    // Compatibility with the first release's full-charge tracker entry points.
    fun recordIfFullAndPlugged(context: Context) = syncChargingState(context)
}
