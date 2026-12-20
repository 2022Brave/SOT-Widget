package com.personal.sotwidget

/** Observed discharge only: no interpolation across gaps longer than an hour or
 * across known plugged samples. Split short intervals at calendar bucket boundaries. */
object BatteryIntelligence {
    data class Drain(val points:Double,val observedMs:Long) {
        val rate:Double? get()=if(observedMs>0L) points*3_600_000.0/observedMs else null
    }
    fun discharge(samples:List<BatteryHistorySample>,buckets:List<AnalyticsBucket>):List<Drain> {
        val points=DoubleArray(buckets.size)
        val observed=LongArray(buckets.size)
        val sorted=samples.filter { it.level in 0..100 }.sortedBy { it.timestamp }
        for((a,b) in sorted.zipWithNext()) {
            val elapsed=b.timestamp-a.timestamp
            if(a.plugged || b.plugged || elapsed !in 1L..3_600_000L) continue
            val drop=(a.level-b.level).coerceAtLeast(0)
            for((i,bucket) in buckets.withIndex()) {
                val overlap=(minOf(b.timestamp,bucket.end)-maxOf(a.timestamp,bucket.start)).coerceAtLeast(0L)
                if(overlap==0L) continue
                points[i]+=drop*overlap.toDouble()/elapsed
                observed[i]+=overlap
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
