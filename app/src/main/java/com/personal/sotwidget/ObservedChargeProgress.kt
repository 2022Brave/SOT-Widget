package com.personal.sotwidget

/** Endpoint observations, never a substitute for measured current or watts. */
internal object ObservedChargeProgress {
    private const val MIN_RATE_DURATION_MS = 5L * 60L * 1000L
    fun counterGainMah(startUah: Int?, endUah: Int?): Double? {
        if (startUah == null || endUah == null || startUah <= 0 || endUah <= 0) return null
        return (endUah.toLong() - startUah.toLong()) / 1000.0
    }
    // Quantized battery percentage needs both sufficient time and at least two level steps.
    // This includes any observed pause; it is not instantaneous or predicted charge speed.
    fun rate(startLevel: Int, endLevel: Int, durationMs: Long): Double? {
        if (startLevel !in 0..100 || endLevel !in 0..100 || durationMs < MIN_RATE_DURATION_MS) return null
        val gain = endLevel - startLevel
        if (gain < 2) return null
        return gain * 3_600_000.0 / durationMs
    }
    fun mergeSource(previous: String, observed: String): String =
        if (previous == observed) previous else "Mixed sources"
}
