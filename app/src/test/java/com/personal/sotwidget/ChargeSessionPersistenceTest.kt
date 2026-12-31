package com.personal.sotwidget

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class ChargeSessionPersistenceTest {
    private val b = BatterySnapshot(17, 1, BatteryManager.BATTERY_STATUS_CHARGING,
        3, 0, 20.8f, 2, 22, 1269000, "AC")

    @Test fun pauseAndSourceChangeRetainGainAndUnavailablePower() {
        val context = RuntimeEnvironment.getApplication()
        ChargeTracker.sample(context, b)
        val start = ChargeTracker.sessionStart(context)
        assertTrue(start > 0)
        val paused = b.copy(level = 19, plugged = 2, source = "USB",
            status = BatteryManager.BATTERY_STATUS_NOT_CHARGING, chargeCounterUah = 1300000)
        ChargeTracker.sample(context, paused)
        assertEquals(start, ChargeTracker.sessionStart(context))
        assertEquals(31.0, ChargeTracker.sessionChargeGainMah(context, paused)!!, .001)
        ChargeTracker.sample(context, paused.copy(plugged = 0, source = "On battery", observationAvailable = false))
        assertEquals(start, ChargeTracker.sessionStart(context))
        val end = paused.copy(level = 20, chargeCounterUah = 1318000, plugged = 0, source = "On battery",
            status = BatteryManager.BATTERY_STATUS_DISCHARGING)
        ChargeTracker.sample(context, end)
        assertFalse(ChargeTracker.isChargingSessionActive(context))
        val session = ChargeTracker.sessions(context).single()
        assertEquals(17, session.startLevel)
        assertEquals(20, session.endLevel)
        assertEquals(49.0, session.chargeGainMah!!, .001)
        assertEquals(0f, session.peakWatts, .001f)
        assertEquals("Mixed sources · power not reported", session.charger)
        assertNull(session.observedRate)
    }

    @Test fun historyPersistsSourceTransitionsAndNullableReadings() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        BatteryHistory.record(context, b, now)
        BatteryHistory.record(context, b.copy(level = 18, source = "USB", plugged = 2,
            currentUa = Int.MIN_VALUE, chargeCounterUah = -1), now + 1000)
        val samples = BatteryHistory.samplesBetween(context, now, now + 2000)
        assertEquals(2, samples.size)
        assertEquals(1269000, samples.first().chargeCounterUah!!)
        assertEquals(0f, samples.first().reportedSignedCurrentMa!!, .001f)
        assertFalse(samples.first().currentAvailable)
        assertNull(samples.last().chargeCounterUah)
        assertNull(samples.last().reportedSignedCurrentMa)
        assertEquals("USB", samples.last().source)
    }

    @Test fun oldPositivePeaksDoNotMaskNewSmallerValidatedPeaks() {
        val context = RuntimeEnvironment.getApplication()
        val p = context.getSharedPreferences("sot_widget_charging", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        p.edit()
            .putFloat("peak_w_ever", 55f)
            .putString("peak_charger", "AC · 50W+")
            .putLong("session_start", now - 600_000L)
            .putInt("session_start_level", 17)
            .putString("session_source", "AC")
            .putString("session_charger", "AC · 50W+")
            .putFloat("session_peak_w", 55f)
            .putString("sessions", """[{"started":${now-900000},"ended":${now-600001},"duration":299999,"startLevel":10,"endLevel":17,"peakW":55,"charger":"AC · 50W+"}]""")
            .putString("charger_profiles", """{"AC · 50W+":{"count":1,"peakW":55}}""")
            .apply()
        assertEquals(0f, ChargeTracker.peakEver(context), .001f)
        assertEquals(0f, ChargeTracker.currentSessionPeak(context), .001f)
        assertEquals(55f, ChargeTracker.legacyPeakEver(context)!!, .001f)
        val legacySession = ChargeTracker.sessions(context).single()
        assertEquals(0f, legacySession.peakWatts, .001f)
        assertEquals(55f, legacySession.legacyPeakWatts!!, .001f)
        assertEquals("AC · power not reported", legacySession.charger)

        ChargeTracker.sample(context, b.copy(voltageMv = 4000, currentUa = 2000000))
        assertEquals(8f, ChargeTracker.currentSessionPeak(context), .001f)
        assertEquals(8f, ChargeTracker.peakEver(context), .001f)
        ChargeTracker.sample(context, b.copy(level = 20, plugged = 0,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING, source = "On battery"))
        val sessions = ChargeTracker.sessions(context)
        assertEquals(2, sessions.size)
        assertEquals(8f, sessions.first().peakWatts, .001f)
        assertEquals(55f, sessions.first().legacyPeakWatts!!, .001f)
        assertEquals(55f, sessions.last().legacyPeakWatts!!, .001f)
        assertEquals(8.0, BatteryIntelligence.compare(sessions).single().medianPeak!!, .001)
        val profiles = ChargeTracker.chargerProfiles(context)
        assertEquals(2, profiles.sumOf { it.count })
        assertEquals(8f, profiles.first().peakWatts, .001f)
        assertEquals(55f, profiles.first().legacyPeakWatts!!, .001f)
        assertEquals("AC · legacy power unverified", profiles.last().label)
        assertEquals(0f, profiles.last().peakWatts, .001f)
        assertEquals(55f, profiles.last().legacyPeakWatts!!, .001f)
        assertEquals(55f, ChargeTracker.legacyPeakEver(context)!!, .001f)
    }

    @Test fun historyRequiresSignedPositiveCurrentAndMatchingVoltage() {
        val base = BatteryHistorySample(100L, 20, 20.8f, 4f, 2000f, 8f, true, "AC",
            currentAvailable = true, activelyCharging = true, reportedSignedCurrentMa = 2000f)
        assertEquals(8f, base.validatedChargingPowerW!!, .001f)
        assertNull(base.unverifiedRecordedPowerW)
        for (unverified in listOf(base.copy(reportedSignedCurrentMa = null),
            base.copy(reportedSignedCurrentMa = -2000f), base.copy(reportedSignedCurrentMa = 0f),
            base.copy(voltageV = .003f), base.copy(powerW = 80f), base.copy(plugged = false),
            base.copy(activelyCharging = false), base.copy(currentAvailable = false))) {
            assertNull(unverified.validatedChargingPowerW)
            assertEquals(unverified.powerW, unverified.unverifiedRecordedPowerW!!, .001f)
        }
        assertNull(base.copy(powerW = 0f).unverifiedRecordedPowerW)
        assertNull(base.copy(powerW = Float.NaN).validatedChargingPowerW)
        assertNull(b.copy(voltageMv = 4000, currentUa = 2000000, observationAvailable = false).chargingPowerW)
    }

    @Test fun legacySamplesSurviveHistoryRewriteWithoutBecomingValidated() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val p = context.getSharedPreferences("sot_widget_battery_history", android.content.Context.MODE_PRIVATE)
        p.edit().putString("samples", """[{"time":${now-600000},"level":17,"temp":20.8,"voltage":4,"current":2000,"power":8,"plugged":true,"source":"AC","currentAvailable":true,"activelyCharging":true}]""").apply()
        BatteryHistory.record(context, b.copy(voltageMv = 4000, currentUa = 2000000), now)
        val samples = BatteryHistory.samplesBetween(context, now - 600000, now + 1)
        assertEquals(2, samples.size)
        assertEquals(8f, samples.first().unverifiedRecordedPowerW!!, .001f)
        assertNull(samples.first().validatedChargingPowerW)
        assertEquals(8f, samples.last().validatedChargingPowerW!!, .001f)
    }

    @Test fun fullClosesChargingRecordButSotStartsOnlyAtPhysicalUnplug() {
        val context = RuntimeEnvironment.getApplication()
        WidgetPreferences.setLastFullCharge(context, 1L)
        ChargeTracker.sample(context, b)
        val full = b.copy(level = 100, status = BatteryManager.BATTERY_STATUS_FULL)
        ChargeTracker.sample(context, full)
        assertEquals(1, ChargeTracker.sessionCount(context))
        assertFalse(ChargeTracker.isChargingSessionActive(context))
        assertEquals(1L, ChargeTracker.lastChargeEndedAt(context))
        ChargeTracker.sample(context, full)
        assertEquals(1L, ChargeTracker.lastChargeEndedAt(context))
        val unplugged = full.copy(plugged = 0, status = BatteryManager.BATTERY_STATUS_DISCHARGING, source = "On battery")
        ChargeTracker.sample(context, unplugged)
        val boundary = ChargeTracker.lastChargeEndedAt(context)
        assertTrue(boundary > 1L)
        assertEquals(1, ChargeTracker.sessionCount(context))
        ChargeTracker.sample(context, unplugged)
        ChargeTracker.onPowerDisconnected(context, unplugged)
        assertEquals(boundary, ChargeTracker.lastChargeEndedAt(context))
    }

    @Test fun connectedIdleThenUnplugResetsSotWithoutInventingAChargeSession() {
        val context = RuntimeEnvironment.getApplication()
        val idle = b.copy(status = BatteryManager.BATTERY_STATUS_NOT_CHARGING)
        ChargeTracker.sample(context, idle)
        assertEquals(0, ChargeTracker.sessionCount(context))
        assertFalse(ChargeTracker.isChargingSessionActive(context))
        ChargeTracker.sample(context, idle.copy(plugged = 0, observationAvailable = false))
        assertEquals(0L, ChargeTracker.lastChargeEndedAt(context))
        ChargeTracker.sample(context, idle.copy(plugged = 0, status = BatteryManager.BATTERY_STATUS_DISCHARGING, source = "On battery"))
        assertTrue(ChargeTracker.lastChargeEndedAt(context) > 0L)
        assertEquals(0, ChargeTracker.sessionCount(context))
    }

    @Test fun staleStickyStateAfterBroadcastCannotReopenSessionOrInventEndpoint() {
        val context = RuntimeEnvironment.getApplication()
        ChargeTracker.sample(context, b)
        ChargeTracker.onPowerDisconnected(context, b)
        val boundary = ChargeTracker.lastChargeEndedAt(context)
        assertTrue(boundary > 0L)
        assertFalse(ChargeTracker.isChargingSessionActive(context))
        val ended = ChargeTracker.sessions(context).single()
        assertEquals(-1, ended.endLevel)
        assertEquals("17% → Unavailable", ended.levelTransitionLabel)
        assertNull(ended.endCounterUah)
        assertNull(ended.chargeGainMah)
        ChargeTracker.sample(context, b) // still the prior connected sticky reading
        assertFalse(ChargeTracker.isChargingSessionActive(context))
        assertEquals(boundary, ChargeTracker.lastChargeEndedAt(context))
        ChargeTracker.onPowerConnected(context, b.copy(plugged = 0)) // stale disconnected sticky
        assertEquals(boundary, ChargeTracker.lastChargeEndedAt(context))
        ChargeTracker.sample(context, b.copy(plugged = 0))
        assertEquals(boundary, ChargeTracker.lastChargeEndedAt(context))
        ChargeTracker.sample(context, b)
        assertTrue(ChargeTracker.isChargingSessionActive(context))
        assertEquals(1, ChargeTracker.sessionCount(context))
    }


    @Test fun contradictoryStickyReadingCannotClaimChargingInUiOrNotification() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = context.getSharedPreferences("sot_widget_charging", android.content.Context.MODE_PRIVATE)
        preferences.edit().putBoolean("observed_connection_plugged", false)
            .putLong("connection_event_elapsed", android.os.SystemClock.elapsedRealtime()).apply()
        val stale = b.copy(voltageMv = 4000, currentUa = 2000000)
        val shown = ChargeTracker.presentationSnapshot(context, stale)
        assertFalse(shown.observationAvailable)
        assertEquals(17, shown.level)
        assertNull(shown.chargingPowerW)
        assertEquals("Charge state unavailable", ChargingReading.from(shown).stateText)
        val confirmed = stale.copy(plugged = 0, status = BatteryManager.BATTERY_STATUS_DISCHARGING, source = "On battery")
        assertEquals(confirmed, ChargeTracker.presentationSnapshot(context, confirmed))
        assertEquals("Unavailable", ChargeSession.levelLabel(-1))
        assertEquals("100%", ChargeSession.levelLabel(100))
    }

    @Test fun sessionTimeAndRateUseElapsedClockAndPersistPauseTemperatureAndEndReason() {
        val context = RuntimeEnvironment.getApplication()
        val start = ChargeMoment(1_800_000_000_000L, 100_000L, 7, "first")
        ChargeTracker.sampleAt(context, b, start)
        val pause = b.copy(level = 18, status = BatteryManager.BATTERY_STATUS_NOT_CHARGING, temperatureC = 23f)
        ChargeTracker.sampleAt(context, pause, start.copy(wallMs = start.wallMs + 90_000L, elapsedMs = 190_000L))
        val finalMoment = start.copy(wallMs = start.wallMs - 3_600_000L, elapsedMs = 400_000L, process = "second")
        val final = b.copy(level = 20, temperatureC = 25.4f, chargeCounterUah = 1318000)
        assertEquals(300_000L, ChargeTracker.sessionDurationAt(context, finalMoment))
        assertEquals(36.0, ChargeTracker.sessionRateAt(context, final, finalMoment)!!, .001)
        ChargeTracker.sampleAt(context, final.copy(plugged = 0, source = "On battery",
            status = BatteryManager.BATTERY_STATUS_DISCHARGING), finalMoment)
        val session = ChargeTracker.sessions(context).single()
        assertEquals(300_000L, session.durationMs)
        assertEquals(ChargeDurationBasis.ELAPSED, session.durationBasis)
        assertEquals(ChargeEndReason.UNPLUGGED, session.endReason)
        assertTrue(session.endedAt < session.startedAt)
        assertEquals(true, session.pauseObserved)
        assertEquals(20.8f, session.startTemperatureC!!, .001f)
        assertEquals(25.4f, session.endTemperatureC!!, .001f)
        assertEquals(49.0, session.chargeGainMah!!, .001)
        assertEquals(36.0, session.observedRate!!, .001)
        assertEquals(1, BatteryIntelligence.compare(listOf(session)).single().rateSessions)
    }

    @Test fun rebootClosesPriorObservationAtLastCheckpointWithoutBorrowingNewEndpoint() {
        val context = RuntimeEnvironment.getApplication()
        WidgetPreferences.setLastFullCharge(context, 1L)
        val start = ChargeMoment(1_800_000_000_000L, 100_000L, 7, "first")
        ChargeTracker.sampleAt(context, b, start)
        val last = start.copy(wallMs = start.wallMs + 300_000L, elapsedMs = 400_000L)
        ChargeTracker.sampleAt(context, b.copy(level = 20, chargeCounterUah = 1318000,
            temperatureC = 22f, voltageMv = 4000, currentUa = 2000000), last)
        val reboot = start.copy(wallMs = start.wallMs + 3_600_000L, elapsedMs = 800_000L, bootCount = 8, process = "second")
        ChargeTracker.sampleAt(context, b.copy(level = 60, chargeCounterUah = 3600000), reboot)
        val session = ChargeTracker.sessions(context).single()
        assertEquals(ChargeEndReason.INTERRUPTED, session.endReason)
        assertEquals(last.wallMs, session.endedAt)
        assertEquals(300_000L, session.verifiedDurationMs)
        assertEquals(20, session.endLevel)
        assertEquals(49.0, session.chargeGainMah!!, .001)
        assertEquals(8f, session.peakWatts, .001f)
        assertNull(session.observedRate)
        assertNull(BatteryIntelligence.compare(listOf(session)).single().gainRate)
        assertTrue(ChargeTracker.isChargingSessionActive(context))
        assertEquals(reboot.wallMs, ChargeTracker.sessionStart(context))
        assertEquals(0, ChargeTracker.sessionGain(context, 60))
        assertEquals(1L, ChargeTracker.lastChargeEndedAt(context))
    }

    @Test fun legacyWallDurationIsRetainedButNotTreatedAsVerifiedRate() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("sot_widget_charging", android.content.Context.MODE_PRIVATE).edit()
            .putString("sessions", """[{"started":1000,"ended":601000,"duration":600000,"startLevel":17,"endLevel":20,"validatedPeakW":8,"charger":"AC"}]""")
            .apply()
        val legacy = ChargeTracker.sessions(context).single()
        assertEquals(600_000L, legacy.durationMs)
        assertEquals(ChargeDurationBasis.LEGACY_WALL, legacy.durationBasis)
        assertEquals("0h 10m · legacy estimate", legacy.durationLabel)
        assertNull(legacy.verifiedDurationMs)
        assertNull(legacy.observedRate)
        val stats = BatteryIntelligence.compare(listOf(legacy)).single()
        assertEquals(8.0, stats.medianPeak!!, .001)
        assertEquals(0, stats.rateSessions)
    }

    @Test fun clockRollbackDoesNotSuppressNewBatteryHistorySamples() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        BatteryHistory.record(context, b, now + 3_600_000L)
        BatteryHistory.record(context, b, now)
        val stored = BatteryHistory.samplesBetween(context, now, now + 3_600_001L)
        assertEquals(2, stored.size)
        assertEquals(1, BatteryHistory.samples(context).size)
        assertEquals(now, BatteryHistory.samples(context).single().timestamp)
    }
    @Test fun missingBootCountAndProcessLossDoesNotJoinUnverifiedSessions() {
        val context = RuntimeEnvironment.getApplication()
        val start = ChargeMoment(1_800_000_000_000L, 100_000L, -1, "first")
        ChargeTracker.sampleAt(context, b, start)
        val next = start.copy(wallMs = start.wallMs + 600_000L, elapsedMs = 700_000L, process = "second")
        assertNull(ChargeTracker.sessionDurationAt(context, next))
        ChargeTracker.sampleAt(context, b.copy(level = 25), next)
        val session = ChargeTracker.sessions(context).single()
        assertEquals(ChargeEndReason.INTERRUPTED, session.endReason)
        assertEquals(17, session.endLevel)
        assertNull(session.observedRate)
        assertEquals(next.wallMs, ChargeTracker.sessionStart(context))
    }
    @Test fun historyCaptureAndCycleBaselineBreakAcrossUnknownStateAndClockChanges() {
        val context = RuntimeEnvironment.getApplication()
        val wall = 1_800_000_000_000L
        val battery = b.copy(plugged = 0, status = android.os.BatteryManager.BATTERY_STATUS_DISCHARGING, source = "On battery", level = 80)
        fun sample(level:Int, elapsed:Long, time:Long=wall+elapsed, boot:Int=1, available:Boolean=true) =
            ChargeTracker.sampleAt(context, battery.copy(level=level, observationAvailable=available),
                ChargeMoment(time,elapsed,boot,"test"))
        sample(80,0)
        sample(79,300_000)
        sample(78,301_000, available=false)
        sample(77,302_000)
        sample(76,602_000)
        sample(75,902_000,time=wall+3_000_000)
        sample(74,1_202_000,time=wall+3_300_000)
        sample(73,1_000,time=wall+3_600_000,boot=2)
        val rows=BatteryHistory.samplesBetween(context,wall,wall+4_000_000)
        assertEquals(7,rows.size)
        assertTrue(rows.all { it.hasIntervalProvenance })
        assertEquals(listOf(1L,2L,3L,4L,5L,6L,7L),rows.map { it.sequence })
        val pairs=BatteryHistoryIntervals.pairs(rows)
        assertEquals(listOf(80 to 79,77 to 76,75 to 74),pairs.map { it.first.level to it.second.level })
        assertEquals(3f,ChargeTracker.estimatedDischargedPercent(context),.001f)
    }

    @Test fun explicitWallClockChangeBreaksDischargeContinuityWithoutErasingHistory() {
        val context = RuntimeEnvironment.getApplication()
        val start = ChargeMoment(1_800_000_000_000L,100_000L,7,"test")
        val unplugged = b.copy(plugged=0,status=BatteryManager.BATTERY_STATUS_DISCHARGING,source="On battery",level=80)
        ChargeTracker.sampleAt(context,unplugged,start)
        ChargeTracker.sampleAt(context,unplugged.copy(level=79),start.copy(wallMs=start.wallMs+300_000,elapsedMs=400_000))
        ChargeTracker.onWallClockChanged(context)
        ChargeTracker.sampleAt(context,unplugged.copy(level=78),start.copy(wallMs=start.wallMs+600_000,elapsedMs=700_000))
        assertEquals(1f,ChargeTracker.estimatedDischargedPercent(context),.001f)
        val rows=BatteryHistory.samplesBetween(context,start.wallMs,start.wallMs+600_001)
        assertEquals(3,rows.size)
        assertEquals(1,BatteryHistoryIntervals.pairs(rows).size)
        val charging = start.copy(wallMs=start.wallMs+700_000,elapsedMs=800_000)
        ChargeTracker.sampleAt(context,b,charging)
        ChargeTracker.onWallClockChanged(context)
        assertEquals(60_000L,ChargeTracker.sessionDurationAt(context,charging.copy(wallMs=charging.wallMs-10_000,elapsedMs=860_000)))
        assertTrue(ChargeTracker.isChargingSessionActive(context))
    }

    @Test fun malformedRawConnectionDoesNotEndActiveSession() {
        val context = RuntimeEnvironment.getApplication()
        val start = ChargeMoment(1_800_000_000_000L,100_000L,7,"test")
        ChargeTracker.sampleAt(context,b,start)
        val raw=BatteryObservation.from(19,100,0,BatteryManager.BATTERY_STATUS_CHARGING)
        ChargeTracker.sampleAt(context,b.copy(level=raw.level,plugged=raw.plugged,status=raw.status,
            observationAvailable=raw.available,source=raw.source),start.copy(wallMs=start.wallMs+60_000,elapsedMs=160_000))
        assertTrue(ChargeTracker.isChargingSessionActive(context))
        assertTrue(ChargeTracker.sessions(context).isEmpty())
        val end = b.copy(level=20,plugged=0,status=BatteryManager.BATTERY_STATUS_DISCHARGING,source="On battery")
        ChargeTracker.sampleAt(context,end,start.copy(wallMs=start.wallMs+300_000,elapsedMs=400_000))
        assertEquals(1,ChargeTracker.sessions(context).size)
        assertEquals(ChargeEndReason.UNPLUGGED,ChargeTracker.sessions(context).single().endReason)
    }
}
