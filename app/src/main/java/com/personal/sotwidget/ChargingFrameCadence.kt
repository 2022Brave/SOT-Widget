package com.personal.sotwidget

/**
 * Display-clock frame budget. Only draw on eligible vsyncs, without accumulating
 * a queue of missed frames or rounding the target interval to milliseconds.
 */
internal class ChargingFrameCadence {
    private var targetHz=0
    private var nextDueNanos=0L

    fun reset() {
        targetHz=0
        nextDueNanos=0L
    }

    fun shouldDraw(frameTimeNanos:Long, hz:Int):Boolean {
        if(hz<=0) { reset(); return false }
        val interval=1_000_000_000L/hz.coerceAtMost(240)
        if(targetHz!=hz) {
            targetHz=hz
            nextDueNanos=frameTimeNanos+interval
            return true
        }
        // Allow small refresh-rate quantization/jitter, but never issue a
        // catch-up burst after a stalled UI thread.
        if(frameTimeNanos+250_000L<nextDueNanos) return false
        nextDueNanos+=interval
        if(nextDueNanos<=frameTimeNanos) nextDueNanos=frameTimeNanos+interval
        return true
    }
}
