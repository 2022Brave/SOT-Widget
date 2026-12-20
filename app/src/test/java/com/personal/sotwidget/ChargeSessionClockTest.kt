package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test

class ChargeSessionClockTest {
    @Test fun sameBootElapsedIgnoresForwardAndBackwardWallClockJumps() {
        val start = ChargeMoment(1_000_000L, 100_000L, 7, "process-a")
        assertEquals(300_000L, start.copy(wallMs = 20_000_000, elapsedMs = 400_000).elapsedSince(start))
        assertEquals(300_000L, start.copy(wallMs = 100_000, elapsedMs = 400_000, process = "process-b").elapsedSince(start))
    }

    @Test fun identicalOrGreaterElapsedAfterRebootIsNotContinuity() {
        val start = ChargeMoment(1_000_000L, 100_000L, 7, "process-a")
        assertNull(start.copy(bootCount = 8, elapsedMs = 900_000, process = "process-b").elapsedSince(start))
        assertNull(start.copy(elapsedMs = 10_000).elapsedSince(start))
    }

    @Test fun unavailableBootCountFallsBackOnlyToSameProcess() {
        val start = ChargeMoment(1_000_000L, 100_000L, -1, "process-a")
        assertEquals(300_000L, start.copy(elapsedMs = 400_000).elapsedSince(start))
        assertNull(start.copy(process = "process-b", elapsedMs = 400_000).elapsedSince(start))
    }
}
