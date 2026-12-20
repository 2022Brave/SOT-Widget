package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class BatteryIntelligenceTest {
    private fun sample(t:Long,level:Int,plugged:Boolean=false,seq:Long=1L,boot:Int=1,segment:Long=0L,elapsed:Long=t)=
        BatteryHistorySample(t,level,30f,4f,0f,0f,plugged,"AC",elapsedMs=elapsed,bootCount=boot,processToken="process",sequence=seq,segment=segment)
    @Test fun drainCrossesBucketWithoutDoubleCounting() {
        val buckets=listOf(AnalyticsBucket("A",0,1800000),AnalyticsBucket("B",1800000,3600000))
        val result=BatteryIntelligence.discharge(listOf(sample(0,80),sample(3600000,76,seq=2)),buckets)
        assertEquals(2.0,result[0].points,.001)
        assertEquals(2.0,result[1].points,.001)
        assertEquals(1800000L,result[1].observedMs)
        assertEquals(4.0,result[1].rate!!,.001)
    }
    @Test fun pluggedAndLongGapsAreMissingRatherThanZero() {
        val buckets=listOf(AnalyticsBucket("A",0,9000000))
        val result=BatteryIntelligence.discharge(listOf(sample(0,80),sample(600000,79,true,seq=2),sample(1200000,79,seq=3),sample(9000000,60,seq=4)),buckets).single()
        assertNull(result.rate)
        assertEquals(0L,result.observedMs)
    }
    @Test fun zeroDrainIsAnObservedValue() {
        val result=BatteryIntelligence.discharge(listOf(sample(0,50),sample(600000,50,seq=2)),listOf(AnalyticsBucket("A",0,600000))).single()
        assertEquals(0.0,result.rate!!,.001)
    }
    @Test fun legacyRebootClockStepMissingCaptureAndLevelIncreaseNeverBecomeZeroDrain() {
        val a=sample(1_000L,80)
        val b=sample(601_000L,78,seq=2)
        val bucket=listOf(AnalyticsBucket("A",0,1_000_000))
        for (other in listOf(b.copy(elapsedMs=null), b.copy(bootCount=2), b.copy(elapsedMs=20_000),
            b.copy(segment=1), b.copy(sequence=3), b.copy(level=81))) {
            val drain=BatteryIntelligence.discharge(listOf(a,other),bucket).single()
            assertNull(drain.rate)
            assertEquals(0L,drain.observedMs)
        }
        assertNull(BatteryIntelligence.discharge(listOf(a.copy(bootCount=-1,processToken="old"),
            b.copy(bootCount=-1,processToken="new")),bucket).single().rate)
    }
    @Test fun elapsedRateAndCalendarApportionmentDoNotUseWallClockDrift() {
        val a=sample(1_000L,80,elapsed=0)
        val b=sample(602_000L,79,seq=2,elapsed=600_000)
        val buckets=listOf(AnalyticsBucket("A",1_000,301_500),AnalyticsBucket("B",301_500,602_000))
        val result=BatteryIntelligence.discharge(listOf(a,b),buckets)
        assertEquals(600_000L,result.sumOf { it.observedMs })
        assertEquals(1.0,result.sumOf { it.points },.001)
        assertEquals(6.0,result[0].rate!!,.001)
    }
    @Test fun overlappingWallSegmentsAfterRollbackAreNotDoubleCounted() {
        val samples=listOf(sample(1_000,80), sample(601_000,79,seq=2),
            sample(300_000,78,seq=3,segment=1,elapsed=1_000_000),
            sample(900_000,77,seq=4,segment=1,elapsed=1_600_000))
        assertTrue(BatteryHistoryIntervals.pairs(samples).isEmpty())
        assertNull(BatteryIntelligence.discharge(samples,listOf(AnalyticsBucket("A",0,1_000_000))).single().rate)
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
