package com.personal.sotwidget

/**
 * In-memory, user-started observation window. Monotonic time avoids extending a
 * capture because the wall clock changed. A duplicate start cannot renew it.
 */
internal class ChargeObservationWindow {
    private var deadline = 0L
    private var presented: PresentationKey? = null

    fun begin(now: Long): Long {
        if (remainingMs(now) == 0L) {
            deadline = now + DURATION_MS
            presented = null
        }
        return deadline
    }

    fun remainingMs(now: Long): Long = (deadline - now).coerceAtLeast(0L)
    fun isActive(now: Long): Boolean = remainingMs(now) > 0L

    /** Only state/level changes require a static widget and notification update.
     * Current and voltage can fluctuate much faster; still sample them on delivered
     * events, but don't redraw every widget merely for a new electrical reading. */
    fun shouldPresent(snapshot: BatterySnapshot): Boolean {
        val key = PresentationKey.from(snapshot)
        if (key == presented) return false
        presented = key
        return true
    }

    data class PresentationKey(val level: Int?, val plugged: Int?, val status: Int?) {
        companion object {
            fun from(snapshot: BatterySnapshot) = PresentationKey(
                snapshot.level.takeIf { it in 0..100 },
                snapshot.plugged.takeIf { snapshot.observationAvailable },
                snapshot.status.takeIf { snapshot.observationAvailable }
            )
        }
    }

    companion object {
        const val DURATION_MS = 2L * 60L * 60L * 1000L
    }
}
