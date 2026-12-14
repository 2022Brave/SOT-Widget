package com.personal.sotwidget
import org.junit.Assert.assertEquals
import org.junit.Test
class RenderBudgetTest {
    @Test fun budgetCountsOnlySlowCpuDraws() {
        val counter=RenderDiagnostics.Counter()
        counter.record(1L,5_000_001L,false,120)
        counter.record(10_000_001L,20_000_001L,true,120)
        counter.record(30_000_001L,40_000_001L,false,30)
        val result=counter.result()!!
        assertEquals(3,result.draws)
        assertEquals(1,result.overBudget)
        assertEquals(1,result.gpuDraws)
    }
}
