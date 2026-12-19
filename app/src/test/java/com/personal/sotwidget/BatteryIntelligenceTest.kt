package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class BatteryIntelligenceTest {
    private fun sample(t:Long,level:Int,plugged:Boolean=false)=BatteryHistorySample(t,level,30f,4f,0f,0f,plugged,"AC")
    @Test fun drainCrossesBucketWithoutDoubleCounting() {
        val buckets=listOf(AnalyticsBucket("A",0,1800000),AnalyticsBucket("B",1800000,3600000))
        val result=BatteryIntelligence.discharge(listOf(sample(0,80),sample(3600000,76)),buckets)
        assertEquals(2.0,result[0].points,.001)
        assertEquals(2.0,result[1].points,.001)
        assertEquals(1800000L,result[1].observedMs)
        assertEquals(4.0,result[1].rate!!,.001)
    }
    @Test fun pluggedAndLongGapsAreMissingRatherThanZero() {
        val buckets=listOf(AnalyticsBucket("A",0,9000000))
        val result=BatteryIntelligence.discharge(listOf(sample(0,80),sample(600000,79,true),sample(1200000,79),sample(9000000,60)),buckets).single()
        assertNull(result.rate)
        assertEquals(0L,result.observedMs)
    }
    @Test fun zeroDrainIsAnObservedValue() {
        val result=BatteryIntelligence.discharge(listOf(sample(0,50),sample(600000,50)),listOf(AnalyticsBucket("A",0,600000))).single()
        assertEquals(0.0,result.rate!!,.001)
    }
    @Test fun compareUsesOnlyValidPeakAndQualifyingGainSessions() {
        val sessions=listOf(ChargeSession(1,3600001,3600000,20,40,20f,"AC · 18–29W"),
            ChargeSession(1,1800001,1800000,40,50,40f,"AC · 30–49W"),
            ChargeSession(1,600001,600000,50,51,0f,"AC · low-power", legacyPeakWatts = 100f),
            ChargeSession(1,3600001,3600000,-1,70,Float.NaN,"AC · low-power"))
        val source=BatteryIntelligence.compare(sessions).single()
        assertEquals(4,source.sessions)
        assertEquals(30.0,source.medianPeak!!,.001)
        assertEquals(2,source.rateSessions)
        assertEquals(20.0,source.gainRate!!,.001)
    }
    @Test fun drawCounterExcludesPausedTimeAndReportsActualGpuSelection() {
        val c=RenderDiagnostics.Counter()
        assertNull(c.result())
        c.record(1_000_000_000L,1_004_000_000L,true)
        c.record(1_020_000_000L,1_026_000_000L,false)
        c.pause()
        c.record(9_000_000_000L,9_002_000_000L,true)
        val result=c.result()!!
        assertEquals(3,result.draws)
        assertEquals(2,result.gpuDraws)
        assertEquals(50.0,result.cadence!!,.001)
        assertEquals(4.0,result.meanMs,.001)
        assertEquals(6.0,result.maxMs,.001)
    }
}
