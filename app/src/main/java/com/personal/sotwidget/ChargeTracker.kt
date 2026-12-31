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
    val legacyPeakWatts: Float? = null,
    val durationBasis: ChargeDurationBasis = ChargeDurationBasis.ELAPSED,
    val endReason: ChargeEndReason = ChargeEndReason.LEGACY,
    val pauseObserved: Boolean? = null,
    val startTemperatureC: Float? = null,
    val endTemperatureC: Float? = null
) {
    val verifiedDurationMs: Long? get() = durationMs.takeIf { durationBasis == ChargeDurationBasis.ELAPSED && it >= 0L }
    val durationLabel: String get() = when (durationBasis) {
        ChargeDurationBasis.ELAPSED -> SotCalculator.formattedTime(durationMs)
        ChargeDurationBasis.LEGACY_WALL -> SotCalculator.formattedTime(durationMs) + " · legacy estimate"
        ChargeDurationBasis.UNAVAILABLE -> "Duration unavailable"
    }
    val chargeGainMah: Double? get() = ObservedChargeProgress.counterGainMah(startCounterUah, endCounterUah)
    val observedRate: Double? get() = if (endReason == ChargeEndReason.INTERRUPTED) null else
        verifiedDurationMs?.let { ObservedChargeProgress.rate(startLevel, endLevel, it) }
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
    private const val KEY_START_ELAPSED = "session_start_elapsed"
    private const val KEY_START_BOOT = "session_start_boot"
    private const val KEY_START_PROCESS = "session_start_process"
    private const val KEY_START_TEMPERATURE = "session_start_temperature"
    private const val KEY_LAST_OBS_WALL = "session_last_observation_wall"
    private const val KEY_LAST_OBS_ELAPSED = "session_last_observation_elapsed"
    private const val KEY_LAST_OBS_BOOT = "session_last_observation_boot"
    private const val KEY_LAST_OBS_PROCESS = "session_last_observation_process"
    private const val KEY_LAST_OBS_LEVEL = "session_last_observation_level"
    private const val KEY_LAST_OBS_COUNTER = "session_last_observation_counter"
    private const val KEY_LAST_OBS_STATUS = "session_last_observation_status"
    private const val KEY_LAST_OBS_SOURCE = "session_last_observation_source"
    private const val KEY_LAST_OBS_TEMPERATURE = "session_last_observation_temperature"
    private const val KEY_PAUSE_OBSERVED = "session_pause_observed"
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
    private const val KEY_CONNECTION_EVENT_BOOT = "connection_event_boot"
    private const val KEY_CONNECTION_EVENT_PROCESS = "connection_event_process"
    private const val STICKY_SETTLE_MS = 10_000L
    private const val KEY_CYCLE_LAST_LEVEL = "cycle_last_level"
    private const val KEY_CYCLE_LAST_TIME = "cycle_last_time"
    private const val KEY_CYCLE_LAST_ELAPSED = "cycle_last_elapsed"
    private const val KEY_CYCLE_LAST_BOOT = "cycle_last_boot"
    private const val KEY_CYCLE_LAST_PROCESS = "cycle_last_process"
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
        val moment = ChargeSessionClock.now(context)
        reconcileClock(context, moment)
        invalidateBatteryContinuity(context)
        observeConnection(context, connected = true, fromBroadcast = true, moment = moment)
        // The connection broadcast can precede the updated battery sticky intent.
        // Let sample() start a session only after observing an explicit charging state.
        if (snapshot.observationAvailable && snapshot.plugged != 0) sampleAt(context, snapshot, moment)
    }

    @Synchronized
    fun onPowerDisconnected(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        val moment = ChargeSessionClock.now(context)
        reconcileClock(context, moment)
        invalidateBatteryContinuity(context)
        observeConnection(context, connected = false, fromBroadcast = true, moment = moment)
        if (isChargingSessionActive(context)) {
            // A stale or absent sticky snapshot is not proof of the end-level/counter.
            val confirmed = snapshot.observationAvailable && snapshot.plugged == 0
            finishSession(context, if (confirmed) snapshot.level else -1,
                if (confirmed) snapshot.remainingChargeUah else null, if (confirmed) temperature(snapshot) else null,
                moment, ChargeEndReason.UNPLUGGED)
        }
        if (snapshot.observationAvailable && snapshot.plugged == 0) sampleAt(context, snapshot, moment)
    }

    /**
     * Only unplugging resets the since-last-charge screen-time boundary. Full/idle
     * states may end or pause a charging record while power is still connected.
     * The explicit broadcast is authoritative during its short sticky-intent settling
     * window; do not let a lagging contradictory sample create phantom sessions.
     */
    private fun observeConnection(context: Context, connected: Boolean, fromBroadcast: Boolean, moment: ChargeMoment): Boolean {
        val p = prefs(context)
        val previous = if (p.contains(KEY_CONNECTION_PLUGGED))
            p.getBoolean(KEY_CONNECTION_PLUGGED, false) else null
        val elapsed = moment.elapsedMs
        val pending = p.getLong(KEY_CONNECTION_EVENT_ELAPSED, -1L)
        if (!fromBroadcast && pending >= 0L) {
            if (previous != null && previous != connected && pendingInBoot(p, moment) && elapsed - pending in 0L until STICKY_SETTLE_MS)
                return false
            // Confirmed state or expired/rebooted elapsed clock: trust the fresh observation.
            p.edit().remove(KEY_CONNECTION_EVENT_ELAPSED).remove(KEY_CONNECTION_EVENT_BOOT).remove(KEY_CONNECTION_EVENT_PROCESS).apply()
        }
        if (previous != connected) {
            p.edit().putBoolean(KEY_CONNECTION_PLUGGED, connected).apply()
        }
        if (fromBroadcast) p.edit().putLong(KEY_CONNECTION_EVENT_ELAPSED, elapsed)
            .putInt(KEY_CONNECTION_EVENT_BOOT, moment.bootCount).putString(KEY_CONNECTION_EVENT_PROCESS, moment.process).apply()
        if (!connected && (previous == true || isChargingSessionActive(context) ||
                (fromBroadcast && previous == null))) {
            WidgetPreferences.setLastFullCharge(context, moment.wallMs)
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
        val moment = ChargeSessionClock.now(context)
        return if (pending >= 0L && pendingInBoot(p, moment) && moment.elapsedMs - pending in 0L until STICKY_SETTLE_MS &&
            p.contains(KEY_CONNECTION_PLUGGED) && p.getBoolean(KEY_CONNECTION_PLUGGED, false) != (snapshot.plugged != 0))
            snapshot.copy(observationAvailable = false, source = "Unavailable")
        else snapshot
    }

    private fun pendingInBoot(p: android.content.SharedPreferences, moment: ChargeMoment): Boolean {
        // A pre-upgrade pending marker has no boot identity. The explicit boot
        // receiver clears it; otherwise keep the existing short settling behavior.
        if (!p.contains(KEY_CONNECTION_EVENT_PROCESS)) return true
        val pending = ChargeMoment(0L, p.getLong(KEY_CONNECTION_EVENT_ELAPSED, -1L),
            p.getInt(KEY_CONNECTION_EVENT_BOOT, -1), p.getString(KEY_CONNECTION_EVENT_PROCESS, "") ?: "")
        return moment.sameBoot(pending) == true
    }

    @Synchronized
    fun onBootCompleted(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) {
        val moment = ChargeSessionClock.now(context)
        val p = prefs(context)
        if (!p.contains(KEY_CONNECTION_EVENT_PROCESS) || !pendingInBoot(p, moment)) {
            p.edit().remove(KEY_CONNECTION_EVENT_ELAPSED).remove(KEY_CONNECTION_EVENT_BOOT).remove(KEY_CONNECTION_EVENT_PROCESS).apply()
        }
        reconcileClock(context, moment, bootEvent = true)
        invalidateBatteryContinuity(context)
        sampleAt(context, snapshot, moment)
    }

    @Synchronized
    fun sample(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) =
        sampleAt(context, snapshot, ChargeSessionClock.now(context))

    @Synchronized
    internal fun sampleAt(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment) {
        reconcileClock(context, moment)
        if (!snapshot.observationAvailable || !observeConnection(context, snapshot.plugged != 0, fromBroadcast = false, moment = moment)) {
            invalidateBatteryContinuity(context)
            return
        }
        recordCycleSampleAt(context, snapshot, moment)
        val p = prefs(context)
        if (endsSession(snapshot)) {
            if (p.getLong(KEY_SESSION_START, 0L) > 0L) finishSession(context, snapshot.level, snapshot.remainingChargeUah,
                temperature(snapshot), moment, if (snapshot.plugged == 0) ChargeEndReason.UNPLUGGED else ChargeEndReason.FULL)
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
        if (!isActivelyCharging(snapshot)) {
            if (isChargingSessionActive(context)) checkpoint(context, snapshot, moment)
            return
        }
        if (p.getLong(KEY_SESSION_START, 0L) == 0L) beginSession(context, snapshot, moment)
        else checkpoint(context, snapshot, moment)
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

    private fun temperature(snapshot: BatterySnapshot): Float? = snapshot.temperatureC.takeIf { snapshot.hasTemperature }

    private fun startMoment(p: android.content.SharedPreferences): ChargeMoment? {
        if (!p.contains(KEY_START_ELAPSED)) return null
        return ChargeMoment(p.getLong(KEY_SESSION_START, 0L), p.getLong(KEY_START_ELAPSED, -1L),
            p.getInt(KEY_START_BOOT, -1), p.getString(KEY_START_PROCESS, "") ?: "")
    }

    private fun lastMoment(p: android.content.SharedPreferences): ChargeMoment? {
        if (!p.contains(KEY_LAST_OBS_ELAPSED)) return null
        return ChargeMoment(p.getLong(KEY_LAST_OBS_WALL, 0L), p.getLong(KEY_LAST_OBS_ELAPSED, -1L),
            p.getInt(KEY_LAST_OBS_BOOT, -1), p.getString(KEY_LAST_OBS_PROCESS, "") ?: "")
    }

    private fun checkpointEditor(editor: android.content.SharedPreferences.Editor, snapshot: BatterySnapshot, moment: ChargeMoment) =
        editor.putLong(KEY_LAST_OBS_WALL, moment.wallMs)
            .putLong(KEY_LAST_OBS_ELAPSED, moment.elapsedMs).putInt(KEY_LAST_OBS_BOOT, moment.bootCount)
            .putString(KEY_LAST_OBS_PROCESS, moment.process).putInt(KEY_LAST_OBS_LEVEL, snapshot.level)
            .putInt(KEY_LAST_OBS_COUNTER, snapshot.remainingChargeUah ?: -1)
            .putInt(KEY_LAST_OBS_STATUS, snapshot.status).putString(KEY_LAST_OBS_SOURCE, snapshot.source)
            .putFloat(KEY_LAST_OBS_TEMPERATURE, temperature(snapshot) ?: Float.NaN)

    private fun checkpoint(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment) {
        val p = prefs(context)
        val pause = snapshot.status == android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
            snapshot.status == android.os.BatteryManager.BATTERY_STATUS_DISCHARGING
        val last = lastMoment(p)
        val gap = last?.let { moment.elapsedSince(it) }
        // Avoid preference writes on every UI tick. Retain observed state/level
        // transitions, and at most one periodic recovery checkpoint per minute.
        if (gap != null && gap < 60_000L &&
            p.getInt(KEY_LAST_OBS_LEVEL, -1) == snapshot.level &&
            p.getInt(KEY_LAST_OBS_STATUS, -1) == snapshot.status &&
            p.getString(KEY_LAST_OBS_SOURCE, "") == snapshot.source) return
        val edit = checkpointEditor(p.edit(), snapshot, moment)
        if (pause) edit.putBoolean(KEY_PAUSE_OBSERVED, true)
        edit.apply()
    }

    private fun reconcileClock(context: Context, moment: ChargeMoment, bootEvent: Boolean = false) {
        val p = prefs(context)
        val startWall = p.getLong(KEY_SESSION_START, 0L)
        if (startWall <= 0L) return
        val start = startMoment(p)
        val last = lastMoment(p)
        // A legacy live record is retained on app upgrade, but never receives
        // a verified rate. An explicit boot event interrupts it.
        val interrupted = if (start == null) bootEvent || (last != null && moment.elapsedSince(last) == null) else
            moment.elapsedSince(start) == null || (last != null && moment.elapsedSince(last) == null)
        if (!interrupted) return
        val checkpoint = last?.takeIf { start == null || it.elapsedSince(start) != null }
        val endpoint = checkpoint ?: start ?: ChargeMoment(startWall, -1L, -1, "")
        finishSession(context,
            if (checkpoint != null) p.getInt(KEY_LAST_OBS_LEVEL, -1) else -1,
            if (checkpoint != null) p.getInt(KEY_LAST_OBS_COUNTER, -1).takeIf { it > 0 } else null,
            if (checkpoint != null) p.getFloat(KEY_LAST_OBS_TEMPERATURE, Float.NaN).takeIf { it.isFinite() } else null,
            endpoint, ChargeEndReason.INTERRUPTED)
    }

    private fun beginSession(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment) {
        val p = prefs(context)
        checkpointEditor(p.edit()
            .putLong(KEY_SESSION_START, moment.wallMs)
            .putLong(KEY_START_ELAPSED, moment.elapsedMs)
            .putInt(KEY_START_BOOT, moment.bootCount)
            .putString(KEY_START_PROCESS, moment.process)
            .putFloat(KEY_START_TEMPERATURE, temperature(snapshot) ?: Float.NaN)
            .putBoolean(KEY_PAUSE_OBSERVED, false)
            .putInt(KEY_START_LEVEL, snapshot.level)
            .putInt(KEY_START_COUNTER, snapshot.remainingChargeUah ?: -1)
            .putString(KEY_SESSION_SOURCE, snapshot.source)
            .remove(KEY_SESSION_PEAK)
            .putFloat(KEY_VALID_SESSION_PEAK, snapshot.chargingPowerW ?: 0f)
            .putString(KEY_SESSION_CHARGER, chargerFingerprint(snapshot, snapshot.chargingPowerW ?: 0f)),
            snapshot, moment).apply()
    }

    private fun finishSession(context: Context, endLevel: Int, endCounterUah: Int?, endTemperatureC: Float?,
                              moment: ChargeMoment, reason: ChargeEndReason) {
        val p = prefs(context)
        val start = p.getLong(KEY_SESSION_START, 0L)
        if (start == 0L) return
        val ended = moment.wallMs
        val startClock = startMoment(p)
        val elapsed = startClock?.let { moment.elapsedSince(it) }
        val legacyDuration = (ended - start).takeIf { startClock == null && reason != ChargeEndReason.INTERRUPTED && it >= 0L }
        val basis = when {
            elapsed != null -> ChargeDurationBasis.ELAPSED
            legacyDuration != null -> ChargeDurationBasis.LEGACY_WALL
            else -> ChargeDurationBasis.UNAVAILABLE
        }
        val peak = positivePower(p.getFloat(KEY_VALID_SESSION_PEAK, 0f))
        val legacyPeak = positivePower(p.getFloat(KEY_SESSION_PEAK, 0f))
        val source = p.getString(KEY_SESSION_SOURCE, null)
            ?: p.getString(KEY_SESSION_CHARGER, "Unknown charger")?.substringBefore(" · ")
            ?: "Unknown charger"
        val charger = source + " · " + powerBand(peak)
        val session = JSONObject().apply {
            put("started", start)
            put("ended", ended)
            put("duration", elapsed ?: legacyDuration ?: 0L)
            put("durationBasis", basis.name)
            put("endReason", reason.name)
            if (p.contains(KEY_PAUSE_OBSERVED)) put("pauseObserved", p.getBoolean(KEY_PAUSE_OBSERVED, false))
            p.getFloat(KEY_START_TEMPERATURE, Float.NaN).takeIf { it.isFinite() }?.let { put("startTemperatureC", it.toDouble()) }
            endTemperatureC?.let { put("endTemperatureC", it.toDouble()) }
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
            .remove(KEY_START_ELAPSED)
            .remove(KEY_START_BOOT)
            .remove(KEY_START_PROCESS)
            .remove(KEY_START_TEMPERATURE)
            .remove(KEY_LAST_OBS_WALL)
            .remove(KEY_LAST_OBS_ELAPSED)
            .remove(KEY_LAST_OBS_BOOT)
            .remove(KEY_LAST_OBS_PROCESS)
            .remove(KEY_LAST_OBS_LEVEL)
            .remove(KEY_LAST_OBS_COUNTER)
            .remove(KEY_LAST_OBS_STATUS)
            .remove(KEY_LAST_OBS_SOURCE)
            .remove(KEY_LAST_OBS_TEMPERATURE)
            .remove(KEY_PAUSE_OBSERVED)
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
    private fun invalidateBatteryContinuity(context: Context) {
        BatteryHistory.markDiscontinuity(context)
        val p = prefs(context)
        if (p.contains(KEY_CYCLE_LAST_TIME)) p.edit().remove(KEY_CYCLE_LAST_TIME)
            .remove(KEY_CYCLE_LAST_ELAPSED).remove(KEY_CYCLE_LAST_BOOT).remove(KEY_CYCLE_LAST_PROCESS)
            .remove(KEY_CYCLE_LAST_LEVEL).remove(KEY_CYCLE_LAST_PLUGGED).apply()
    }

    /** A system wall-clock edit invalidates calendar interval continuity even
     * when the time is changed back before our next sample. Elapsed session
     * checkpoints are still valid within the same proven boot. */
    @Synchronized
    fun onWallClockChanged(context: Context) {
        invalidateBatteryContinuity(context)
    }

    @Synchronized
    fun recordCycleSample(context: Context, snapshot: BatterySnapshot = BatteryMonitor.read(context)) =
        recordCycleSampleAt(context, snapshot, ChargeSessionClock.now(context))

    @Synchronized
    internal fun recordCycleSampleAt(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment) {
        if (!snapshot.observationAvailable || snapshot.level !in 0..100) {
            invalidateBatteryContinuity(context)
            return
        }
        // Reuse the exact observation moment instead of sampling a second clock.
        BatteryHistory.recordAt(context, snapshot, moment)
        val p = prefs(context)
        val previousLevel = p.getInt(KEY_CYCLE_LAST_LEVEL, -1)
        val previous = if (p.contains(KEY_CYCLE_LAST_ELAPSED)) ChargeMoment(
            p.getLong(KEY_CYCLE_LAST_TIME, 0L), p.getLong(KEY_CYCLE_LAST_ELAPSED, -1L),
            p.getInt(KEY_CYCLE_LAST_BOOT, -1), p.getString(KEY_CYCLE_LAST_PROCESS, "").orEmpty()) else null
        val gap = previous?.let { BatteryHistoryIntervals.consistentElapsed(it, moment) }
        val wasPlugged = p.getBoolean(KEY_CYCLE_LAST_PLUGGED, true)
        val isPlugged = snapshot.plugged != 0
        if (!isPlugged && !wasPlugged && previousLevel in 0..100 &&
            gap != null && gap in 1L..BatteryHistoryIntervals.MAX_GAP_MS) {
            val discharged = (previousLevel - snapshot.level).coerceAtLeast(0)
            if (discharged > 0) {
                val total = p.getFloat(KEY_CYCLE_DISCHARGED_PERCENT, 0f) + discharged.toFloat()
                p.edit().putFloat(KEY_CYCLE_DISCHARGED_PERCENT, total).apply()
            }
        }
        // Preserve the historical cumulative estimate; only the baseline resets
        // across unavailable observations, power events, boot and clock changes.
        if (previousLevel == snapshot.level && wasPlugged == isPlugged && gap != null && gap < 60_000L) return
        p.edit()
            .putInt(KEY_CYCLE_LAST_LEVEL, snapshot.level)
            .putLong(KEY_CYCLE_LAST_TIME, moment.wallMs)
            .putLong(KEY_CYCLE_LAST_ELAPSED, moment.elapsedMs)
            .putInt(KEY_CYCLE_LAST_BOOT, moment.bootCount)
            .putString(KEY_CYCLE_LAST_PROCESS, moment.process)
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
    fun sessionDurationMs(context: Context): Long? = sessionDurationAt(context, ChargeSessionClock.now(context))

    internal fun sessionDurationAt(context: Context, moment: ChargeMoment): Long? {
        val p = prefs(context)
        val start = startMoment(p) ?: return null
        val last = lastMoment(p)
        if (last != null && moment.elapsedSince(last) == null) return null
        return moment.elapsedSince(start)
    }

    fun sessionObservedRate(context: Context, snapshot: BatterySnapshot): Double? =
        sessionRateAt(context, snapshot, ChargeSessionClock.now(context))

    internal fun sessionRateAt(context: Context, snapshot: BatterySnapshot, moment: ChargeMoment): Double? {
        if (!snapshot.observationAvailable) return null
        val duration = sessionDurationAt(context, moment) ?: return null
        return ObservedChargeProgress.rate(prefs(context).getInt(KEY_START_LEVEL, -1), snapshot.level, duration)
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
            ChargeSession(o.optLong("started"), o.optLong("ended"), o.optLong("duration").coerceAtLeast(0L),
                o.optInt("startLevel", -1), o.optInt("endLevel", -1), peak,
                source + " · " + powerBand(peak),
                o.optInt("startCounterUah", -1).takeIf { it > 0 }, o.optInt("endCounterUah", -1).takeIf { it > 0 }, legacy,
                runCatching { ChargeDurationBasis.valueOf(o.optString("durationBasis")) }.getOrElse {
                    if (o.optLong("duration", -1L) >= 0L) ChargeDurationBasis.LEGACY_WALL else ChargeDurationBasis.UNAVAILABLE
                },
                runCatching { ChargeEndReason.valueOf(o.optString("endReason")) }.getOrDefault(ChargeEndReason.LEGACY),
                if (o.has("pauseObserved")) o.optBoolean("pauseObserved") else null,
                o.optDouble("startTemperatureC", Double.NaN).toFloat().takeIf { it.isFinite() && it in -30f..100f },
                o.optDouble("endTemperatureC", Double.NaN).toFloat().takeIf { it.isFinite() && it in -30f..100f })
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
