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
    val endCounterUah: Int? = null,
    // Old aggregates lack signed-current evidence. Retain them, but never rank them.
    val legacyPeakWatts: Float? = null
) {
    val chargeGainMah: Double? get() = ObservedChargeProgress.counterGainMah(startCounterUah, endCounterUah)
    val observedRate: Double? get() = ObservedChargeProgress.rate(startLevel, endLevel, durationMs)
    val levelTransitionLabel: String get() = levelLabel(startLevel) + " → " + levelLabel(endLevel)

    companion object {
        fun levelLabel(level: Int): String = if (level in 0..100) "$level%" else "Unavailable"
    }
}

data class ChargerProfile(
    val label: String,
    val count: Int,
    val peakWatts: Float,
    val legacyPeakWatts: Float? = null
)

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
    private const val KEY_VALID_SESSION_PEAK = "validated_session_peak_w"
    private const val KEY_VALID_LAST_PEAK = "validated_last_session_peak_w"
    private const val KEY_VALID_PEAK_EVER = "validated_peak_w_ever"
    private const val KEY_VALID_PEAK_CHARGER = "validated_peak_charger"
    private const val KEY_VALID_PROFILES = "validated_charger_profiles"
    // Physical power connection and active charging sessions have different boundaries.
    private const val KEY_CONNECTION_PLUGGED = "observed_connection_plugged"
    private const val KEY_CONNECTION_EVENT_ELAPSED = "connection_event_elapsed"
    private const val STICKY_SETTLE_MS = 10_000L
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
    fun onPowerConnected(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        observeConnection(context, connected = true, fromBroadcast = true)
        // The connection broadcast can precede the updated battery sticky intent.
        // Let sample() start a session only after observing an explicit charging state.
        if (snapshot.observationAvailable && snapshot.plugged != 0) sample(context, snapshot)
        WidgetUpdater.refresh(context)
    }

    @Synchronized
    fun onPowerDisconnected(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        observeConnection(context, connected = false, fromBroadcast = true)
        if (isChargingSessionActive(context)) {
            // A stale or absent sticky snapshot is not proof of the end-level/counter.
            val confirmed = snapshot.observationAvailable && snapshot.plugged == 0
            finishSession(context, if (confirmed) snapshot.level else -1,
                if (confirmed) snapshot.remainingChargeUah else null)
        }
        if (snapshot.observationAvailable && snapshot.plugged == 0) sample(context, snapshot)
        WidgetUpdater.refresh(context)
    }

    /**
     * Only unplugging resets the since-last-charge screen-time boundary. Full/idle
     * states may end or pause a charging record while power is still connected.
     * The explicit broadcast is authoritative during its short sticky-intent settling
     * window; do not let a lagging contradictory sample create phantom sessions.
     */
    private fun observeConnection(context: Context, connected: Boolean, fromBroadcast: Boolean): Boolean {
        val p = prefs(context)
        val previous = if (p.contains(KEY_CONNECTION_PLUGGED))
            p.getBoolean(KEY_CONNECTION_PLUGGED, false) else null
        val elapsed = android.os.SystemClock.elapsedRealtime()
        val pending = p.getLong(KEY_CONNECTION_EVENT_ELAPSED, -1L)
        if (!fromBroadcast && pending >= 0L) {
            if (previous != null && previous != connected && elapsed - pending in 0L until STICKY_SETTLE_MS)
                return false
            // Confirmed state or expired/rebooted elapsed clock: trust the fresh observation.
            p.edit().remove(KEY_CONNECTION_EVENT_ELAPSED).apply()
        }
        if (previous != connected) {
            p.edit().putBoolean(KEY_CONNECTION_PLUGGED, connected).apply()
        }
        if (fromBroadcast) p.edit().putLong(KEY_CONNECTION_EVENT_ELAPSED, elapsed).apply()
        if (!connected && (previous == true || isChargingSessionActive(context) ||
                (fromBroadcast && previous == null))) {
            WidgetPreferences.setLastFullCharge(context, System.currentTimeMillis())
        }
        return true
    }

    /** A contradictory sticky reading during broadcast settling is not a known
     * connection state. Keep independently observed level/temperature for display;
     * suppress state, power and charge-progress claims until reconciliation. */
    @Synchronized
    fun presentationSnapshot(context: Context, snapshot: BatterySnapshot): BatterySnapshot {
        if (!snapshot.observationAvailable) return snapshot
        val p = prefs(context)
        val pending = p.getLong(KEY_CONNECTION_EVENT_ELAPSED, -1L)
        val elapsed = android.os.SystemClock.elapsedRealtime()
        return if (pending >= 0L && elapsed - pending in 0L until STICKY_SETTLE_MS &&
            p.contains(KEY_CONNECTION_PLUGGED) && p.getBoolean(KEY_CONNECTION_PLUGGED, false) != (snapshot.plugged != 0))
            snapshot.copy(observationAvailable = false, source = "Unavailable")
        else snapshot
    }

    @Synchronized
    fun sample(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        if (!snapshot.observationAvailable || !observeConnection(context, snapshot.plugged != 0, fromBroadcast = false)) return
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
                    .putString(KEY_SESSION_CHARGER, source + " · " + powerBand(p.getFloat(KEY_VALID_SESSION_PEAK, 0f))).apply()
            }
        }
        if (!isActivelyCharging(snapshot)) return
        if (p.getLong(KEY_SESSION_START, 0L) == 0L) beginSession(context, snapshot)
        val watts = snapshot.chargingPowerW ?: return
        val currentPeak = positivePower(p.getFloat(KEY_VALID_SESSION_PEAK, 0f))
        if (watts > currentPeak) {
            val fingerprint = (p.getString(KEY_SESSION_SOURCE, snapshot.source) ?: snapshot.source) + " · " + powerBand(watts)
            p.edit().putFloat(KEY_VALID_SESSION_PEAK, watts).putString(KEY_SESSION_CHARGER, fingerprint).apply()
        }
        if (watts > positivePower(p.getFloat(KEY_VALID_PEAK_EVER, 0f))) {
            p.edit().putFloat(KEY_VALID_PEAK_EVER, watts)
                .putString(KEY_VALID_PEAK_CHARGER, chargerFingerprint(snapshot, watts))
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
            .remove(KEY_SESSION_PEAK)
            .putFloat(KEY_VALID_SESSION_PEAK, snapshot.chargingPowerW ?: 0f)
            .putString(KEY_SESSION_CHARGER, chargerFingerprint(snapshot, snapshot.chargingPowerW ?: 0f))
            .apply()
    }

    private fun finishSession(context: Context, endLevel: Int, endCounterUah: Int?) {
        val p = prefs(context)
        val start = p.getLong(KEY_SESSION_START, 0L)
        if (start == 0L) return
        val ended = System.currentTimeMillis()
        val peak = positivePower(p.getFloat(KEY_VALID_SESSION_PEAK, 0f))
        val legacyPeak = positivePower(p.getFloat(KEY_SESSION_PEAK, 0f))
        val source = p.getString(KEY_SESSION_SOURCE, null)
            ?: p.getString(KEY_SESSION_CHARGER, "Unknown charger")?.substringBefore(" · ")
            ?: "Unknown charger"
        val charger = source + " · " + powerBand(peak)
        val session = JSONObject().apply {
            put("started", start)
            put("ended", ended)
            put("duration", (ended - start).coerceAtLeast(0L))
            put("startLevel", p.getInt(KEY_START_LEVEL, -1))
            put("endLevel", endLevel)
            p.getInt(KEY_START_COUNTER, -1).takeIf { it > 0 }?.let { put("startCounterUah", it) }
            endCounterUah?.let { put("endCounterUah", it) }
            put("peakW", legacyPeak.toDouble()) // Preserve pre-upgrade aggregate if present.
            put("validatedPeakW", peak.toDouble())
            put("charger", charger)
        }
        val old = try { JSONArray(p.getString(KEY_SESSIONS, "[]")) } catch (_: Exception) { JSONArray() }
        val updated = JSONArray()
        updated.put(session)
        for (i in 0 until old.length().coerceAtMost(299)) {
            val item = old.optJSONObject(i)
            if (item != null) updated.put(item)
        }
        val profiles = try { JSONObject(p.getString(KEY_VALID_PROFILES, "{}")) } catch (_: Exception) { JSONObject() }
        val profileName = if (peak == 0f && legacyPeak > 0f) source + " · legacy power unverified" else charger
        val profile = profiles.optJSONObject(profileName) ?: JSONObject()
        profile.put("count", profile.optInt("count", 0) + 1)
        profile.put("validatedPeakW", maxOf(positivePower(profile.optDouble("validatedPeakW", 0.0).toFloat()), peak).toDouble())
        profile.put("legacyPeakW", maxOf(positivePower(profile.optDouble("legacyPeakW", 0.0).toFloat()), legacyPeak).toDouble())
        profiles.put(profileName, profile)
        p.edit()
            .putString(KEY_SESSIONS, updated.toString())
            .putString(KEY_VALID_PROFILES, profiles.toString())
            .putInt(KEY_SESSION_COUNT, p.getInt(KEY_SESSION_COUNT, 0) + 1)
            .putFloat(KEY_LAST_SESSION_PEAK, legacyPeak)
            .putFloat(KEY_VALID_LAST_PEAK, peak)
            .remove(KEY_SESSION_START)
            .remove(KEY_START_LEVEL)
            .remove(KEY_START_COUNTER)
            .remove(KEY_SESSION_SOURCE)
            .remove(KEY_SESSION_PEAK)
            .remove(KEY_VALID_SESSION_PEAK)
            .remove(KEY_SESSION_CHARGER)
            .apply()
        // The physical connection observer owns the SOT boundary; a FULL session
        // may close while still plugged in. The calling worker/receiver/activity
        // owns its refresh, avoiding a recursive widget render during sampling.
    }

    private fun positivePower(value: Float): Float = value.takeIf { it.isFinite() && it > 0f } ?: 0f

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
        return positivePower(if (p.getLong(KEY_SESSION_START, 0L) > 0L) p.getFloat(KEY_VALID_SESSION_PEAK, 0f)
        else p.getFloat(KEY_VALID_LAST_PEAK, 0f))
    }
    fun peakEver(context: Context): Float = positivePower(prefs(context).getFloat(KEY_VALID_PEAK_EVER, 0f))
    fun peakCharger(context: Context): String = if (peakEver(context) > 0f)
        prefs(context).getString(KEY_VALID_PEAK_CHARGER, "Not recorded") ?: "Not recorded" else "Not recorded"
    fun legacyPeakEver(context: Context): Float? = positivePower(prefs(context).getFloat(KEY_PEAK_EVER, 0f)).takeIf { it > 0f }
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
    // Kept for compatibility; represents the last observed physical unplug, not FULL.
    fun lastChargeEndedAt(context: Context): Long = WidgetPreferences.lastFullCharge(context)

    fun sessions(context: Context): List<ChargeSession> {
        val array = try { JSONArray(prefs(context).getString(KEY_SESSIONS, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val peak = positivePower(o.optDouble("validatedPeakW", 0.0).toFloat())
            val legacy = positivePower(o.optDouble("peakW", 0.0).toFloat()).takeIf { it > 0f }
            val source = o.optString("charger", "Unknown charger").substringBefore(" · ")
            ChargeSession(o.optLong("started"), o.optLong("ended"), o.optLong("duration"),
                o.optInt("startLevel", -1), o.optInt("endLevel", -1), peak,
                source + " · " + powerBand(peak),
                o.optInt("startCounterUah", -1).takeIf { it > 0 }, o.optInt("endCounterUah", -1).takeIf { it > 0 }, legacy)
        }
    }

    fun chargerProfiles(context: Context): List<ChargerProfile> {
        val p = prefs(context)
        fun read(key: String, legacy: Boolean): List<ChargerProfile> {
            val obj = try { JSONObject(p.getString(key, "{}")) } catch (_: Exception) { JSONObject() }
            val result = mutableListOf<ChargerProfile>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val value = obj.optJSONObject(name) ?: continue
                val peak = if (legacy) 0f else positivePower(value.optDouble("validatedPeakW", 0.0).toFloat())
                val old = positivePower(value.optDouble(if (legacy) "peakW" else "legacyPeakW", 0.0).toFloat()).takeIf { it > 0f }
                val label = name.substringBefore(" · ") + " · " +
                    (if (peak == 0f && old != null) "legacy power unverified" else powerBand(peak))
                result.add(ChargerProfile(label, value.optInt("count").coerceAtLeast(0), peak, old))
            }
            return result
        }
        return (read(KEY_PROFILES, true) + read(KEY_VALID_PROFILES, false))
            .groupBy { it.label }.map { (label, rows) ->
                ChargerProfile(label, rows.sumOf { it.count }, rows.maxOf { it.peakWatts },
                    rows.mapNotNull { it.legacyPeakWatts }.maxOrNull())
            }.sortedWith(compareByDescending<ChargerProfile> { it.peakWatts }.thenByDescending { it.count })
    }

    // Compatibility with the first release's full-charge tracker entry points.
    fun recordIfFullAndPlugged(context: Context) = syncChargingState(context)
}
