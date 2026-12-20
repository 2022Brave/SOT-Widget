package com.personal.sotwidget

/** Observed discharge only: same-boot, nearby, non-overlapping unplugged intervals.
 * Split eligible elapsed intervals at calendar bucket boundaries. */
object BatteryIntelligence {
    data class Drain(val points:Double,val observedMs:Long) {
        val rate:Double? get()=if(observedMs>0L) points*3_600_000.0/observedMs else null
    }
    fun discharge(samples:List<BatteryHistorySample>,buckets:List<AnalyticsBucket>):List<Drain> {
        val points=DoubleArray(buckets.size)
        val observed=LongArray(buckets.size)
        for(pair in BatteryHistoryIntervals.pairs(samples)) {
            val a = pair.first; val b = pair.second
            if(a.plugged || b.plugged || b.level > a.level) continue
            val drop=a.level-b.level
            val wall=b.timestamp-a.timestamp
            for((i,bucket) in buckets.withIndex()) {
                val from = maxOf(a.timestamp,bucket.start)
                val to = minOf(b.timestamp,bucket.end)
                if(to<=from) continue
                points[i]+=drop*(to-from).toDouble()/wall
                // Proportional allocation to calendar buckets, using elapsed
                // duration for rate and avoiding cumulative rounding per bucket.
                observed[i]+=pair.elapsedMs*(to-a.timestamp)/wall - pair.elapsedMs*(from-a.timestamp)/wall
            }
        }
        return buckets.indices.map { Drain(points[it],observed[it]) }
    }
    data class Source(val name:String,val sessions:Int,val medianPeak:Double?,val averageGain:Double?,
                      val gainRate:Double?,val rateSessions:Int)
    fun compare(sessions:List<ChargeSession>):List<Source> =
        sessions.filter { it.startedAt > 0L && it.endedAt > 0L }
            .groupBy { it.charger.substringBefore(" · ").ifBlank { "Unknown" } }
            .map { (source,rows) ->
                val peaks=rows.map { it.peakWatts.toDouble() }.filter { it.isFinite() && it>0 }.sorted()
                val median=if(peaks.isEmpty()) null else (peaks[(peaks.size-1)/2]+peaks[peaks.size/2])/2.0
                val gains=rows.filter { it.endReason != ChargeEndReason.INTERRUPTED && it.startLevel in 0..100 && it.endLevel in 0..100 }
                val qualified=gains.filter { it.observedRate != null }
                val time=qualified.sumOf { it.durationMs }
                val rate=if(time>0) qualified.sumOf { it.endLevel-it.startLevel }*3_600_000.0/time else null
                Source(source,rows.size,median,gains.takeIf { it.isNotEmpty() }?.map { it.endLevel-it.startLevel }?.average(),rate,qualified.size)
            }.sortedWith(compareByDescending<Source> { it.sessions }.thenBy { it.name })
}
