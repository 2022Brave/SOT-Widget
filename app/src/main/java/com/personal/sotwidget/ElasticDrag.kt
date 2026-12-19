package com.personal.sotwidget

import kotlin.math.abs

internal object ElasticDrag {
    data class Shape(val stretch: Float, val bias: Float)
    fun shape(deltaPx: Float, elapsedMs: Long, density: Float, previousBias: Float): Shape {
        if(!deltaPx.isFinite() || !density.isFinite() || density<=0f || elapsedMs<=0L) return Shape(.45f,0f)
        // dp/ms, bounded and low-pass filtered. No modification of SeekBar progress.
        val velocity=(deltaPx/density/elapsedMs).coerceIn(-2f,2f)
        val old=previousBias.takeIf { it.isFinite() }?.coerceIn(-1f,1f) ?: 0f
        val bias=(old*.45f+velocity*.55f).coerceIn(-1f,1f)
        return Shape((.45f+abs(bias)*.55f).coerceIn(.45f,1f),bias)
    }
}
