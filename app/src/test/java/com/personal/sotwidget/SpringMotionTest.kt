package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SpringMotionTest {
    @Test fun springsStartAndEndExactlyAndRemainFinite() {
        for (profile in listOf(SpringMotion.settle, SpringMotion.soft, SpringMotion.lead, SpringMotion.trail, SpringMotion.pop)) {
            assertEquals(0f, SpringMotion.progress(0f,profile),0f)
            assertEquals(1f, SpringMotion.progress(1f,profile),0f)
            assertTrue(SpringMotion.progress(.001f,profile)<.001f)
            assertTrue((0..100).all { SpringMotion.progress(it/100f,profile).isFinite() })
        }
    }

    @Test fun dockStretchesInBothDirectionsWithoutLeavingRail() {
        for ((start,end) in listOf(0f to 4f,4f to 0f)) {
            val frames=(0..100).map { SpringMotion.dockEdges(SpringMotion.Edges(start,start),end,it/100f,4) }
            assertTrue(frames.any { it.high-it.low>.05f })
            assertTrue(frames.all { it.low>=0f && it.high<=4f && it.high-it.low<=.641f })
            assertEquals(end,frames.last().center,0f)
        }
    }

    @Test fun odometerAcceptsOnlyConsecutiveRealReadings() {
        assertTrue(SpringMotion.consecutiveTimer("05:42:18","05:42:19"))
        assertTrue(SpringMotion.consecutiveTimer("05:59:59","06:00:00"))
        assertFalse(SpringMotion.consecutiveTimer("05:42:18","05:42:30"))
        assertFalse(SpringMotion.consecutiveTimer("No charge data","00:00:01"))
        assertFalse(SpringMotion.consecutiveTimer("05:42:19","05:42:18"))
    }
}
