package com.personal.sotwidget

import kotlin.math.*

/** Closed-form unit-mass damped oscillator. Finite, frame-time-driven transitions. */
object SpringMotion {
    data class Profile(val stiffness: Double, val damping: Double, val seconds: Double)
    val settle = Profile(280.0, 22.0, .64)
    val soft = Profile(260.0, 24.0, .60)
    val lead = Profile(620.0, 36.0, .48)
    val trail = Profile(190.0, 19.0, .72)
    val pop = Profile(520.0, 16.0, .46)

    private fun response(time: Double, profile: Profile): Double {
        val decay = profile.damping / 2.0
        val discriminant = profile.stiffness - decay * decay
        val remainder = when {
            discriminant > 1e-8 -> {
                val frequency = sqrt(discriminant)
                exp(-decay * time) * (cos(frequency * time) + decay / frequency * sin(frequency * time))
            }
            discriminant < -1e-8 -> {
                val root = sqrt(-discriminant)
                val a = -decay + root
                val b = -decay - root
                (-b * exp(a * time) + a * exp(b * time)) / (a - b)
            }
            else -> exp(-decay * time) * (1.0 + decay * time)
        }
        return 1.0 - remainder
    }

    fun progress(fraction: Float, profile: Profile): Float {
        if (!fraction.isFinite() || fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        val end = response(profile.seconds, profile)
        return if (abs(end) < 1e-8) fraction
            else (response(fraction * profile.seconds, profile) / end).toFloat()
    }

    data class Edges(val low: Float, val high: Float) {
        val center: Float get() = (low + high) / 2f
    }

    /** Stretch two independently moving edges, bounded to avoid covering several tabs. */
    fun dockEdges(from: Edges, target: Float, fraction: Float, lastIndex: Int): Edges {
        if (lastIndex <= 0) return Edges(0f, 0f)
        val end = target.coerceIn(0f, lastIndex.toFloat())
        if (fraction >= 1f) return Edges(end, end)
        val forward = end >= from.center
        val a = from.low + (end - from.low) * progress(fraction, if (forward) trail else lead)
        val b = from.high + (end - from.high) * progress(fraction, if (forward) lead else trail)
        val center = ((a + b) / 2f).coerceIn(0f, lastIndex.toFloat())
        val half = (abs(a - b) / 2f).coerceAtMost(.32f)
        return Edges((center - half).coerceAtLeast(0f), (center + half).coerceAtMost(lastIndex.toFloat()))
    }

    /** Only consecutive real timer readings roll; corrections and period switches snap. */
    fun consecutiveTimer(previous: String, next: String): Boolean {
        if (previous.length != next.length) return false
        fun seconds(value: String): Long? {
            if (!Regex("[0-9]{2,7}:[0-5][0-9]:[0-5][0-9]").matches(value)) return null
            val parts = value.split(':').map { it.toLong() }
            return parts[0] * 3600 + parts[1] * 60 + parts[2]
        }
        val a = seconds(previous) ?: return false
        val b = seconds(next) ?: return false
        return b - a == 1L
    }
}
