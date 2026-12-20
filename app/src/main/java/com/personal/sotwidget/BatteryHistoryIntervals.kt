package com.personal.sotwidget

import kotlin.math.abs

/** Calendar dates are wall-clock observations; durations require same-boot elapsed evidence. */
internal object BatteryHistoryIntervals {
    private const val CLOCK_TOLERANCE_MS = 2_000L
    const val MAX_GAP_MS = 3_600_000L

    fun consistentElapsed(previous: ChargeMoment, next: ChargeMoment): Long? {
        val elapsed = next.elapsedSince(previous) ?: return null
        val wall = next.wallMs - previous.wallMs
        return elapsed.takeIf { wall >= 0L && abs(wall - elapsed) <= CLOCK_TOLERANCE_MS }
    }

    data class Pairing(val first: BatteryHistorySample, val second: BatteryHistorySample, val elapsedMs: Long)

    fun pairs(samples: List<BatteryHistorySample>): List<Pairing> {
        val candidates = samples.filter { it.sequence != null }.sortedBy { it.sequence }.zipWithNext()
            .mapNotNull { (a, b) ->
                if (a.level !in 0..100 || b.level !in 0..100 || a.segment == null || a.segment != b.segment ||
                    a.sequence == null || b.sequence != a.sequence + 1L || b.timestamp <= a.timestamp) return@mapNotNull null
                val start = a.moment() ?: return@mapNotNull null
                val end = b.moment() ?: return@mapNotNull null
                val elapsed = consistentElapsed(start, end)?.takeIf { it in 1L..MAX_GAP_MS } ?: return@mapNotNull null
                Pairing(a, b, elapsed)
            }.sortedBy { it.first.timestamp }

        // A wall-clock rollback can place two independently observed segments
        // into the same calendar interval. Don't count either overlapping interval twice.
        val result = mutableListOf<Pairing>()
        var groupStart = 0
        var groupEnd = Long.MIN_VALUE
        for (i in candidates.indices) {
            val pair = candidates[i]
            if (pair.first.timestamp >= groupEnd) {
                if (i - groupStart == 1) result.add(candidates[groupStart])
                groupStart = i
                groupEnd = pair.second.timestamp
            } else groupEnd = maxOf(groupEnd, pair.second.timestamp)
        }
        if (candidates.size - groupStart == 1) result.add(candidates[groupStart])
        return result
    }
}
