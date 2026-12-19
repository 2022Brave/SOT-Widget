package com.personal.sotwidget

/** Decorative choreography only. No sensor power value participates in animation timing. */
internal object ChargingMotion {
    fun periodMs(style: ChargingStyle): Long = when (style) {
        ChargingStyle.WIDGET_PULSE -> 3000L
        ChargingStyle.SUPERCAR_HMI -> 1800L
        ChargingStyle.LIQUID_ENERGY -> 3400L
        ChargingStyle.CRYSTAL_CHARGE -> 4200L
        ChargingStyle.PRISM_FLOW -> 3800L
        ChargingStyle.LIQUID_CORE -> 4800L
    }
    fun phase(style: ChargingStyle, elapsedMs: Long): Float =
        (elapsedMs.coerceAtLeast(0L) % periodMs(style)).toFloat() / periodMs(style)
    fun intensity(state: ChargingState, entrance: Float, animate: Boolean): Float =
        if (animate && state == ChargingState.CHARGING) .65f * entrance.coerceIn(0f, 1f) else 0f
    const val COMPLETION_MS = 900L
    fun completion(elapsedMs: Long): Float? =
        if (elapsedMs in 0L until COMPLETION_MS) elapsedMs.toFloat() / COMPLETION_MS else null
}
