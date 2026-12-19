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
}
