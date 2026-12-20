package com.personal.sotwidget

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.util.UUID

/** Wall time is for dates only. Elapsed time is for intervals within a proven boot. */
internal data class ChargeMoment(val wallMs: Long, val elapsedMs: Long, val bootCount: Int, val process: String) {
    fun sameBoot(other: ChargeMoment): Boolean? = when {
        bootCount >= 0 && other.bootCount >= 0 -> bootCount == other.bootCount
        process.isNotEmpty() && process == other.process -> true
        else -> null
    }

    fun elapsedSince(start: ChargeMoment): Long? =
        (elapsedMs - start.elapsedMs).takeIf { sameBoot(start) == true && elapsedMs >= 0L && start.elapsedMs >= 0L && it >= 0L }
}

internal object ChargeSessionClock {
    private val process = UUID.randomUUID().toString()
    // BOOT_COUNT is stable for the lifetime of a process. If the OEM does not
    // expose it, the process identity still proves continuity until process death.
    @Volatile private var cachedBoot: Int? = null

    fun now(context: Context): ChargeMoment {
        val count = cachedBoot ?: run {
            val value = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
            cachedBoot = value
            value
        }
        return ChargeMoment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), count, process)
    }
}

enum class ChargeDurationBasis(val label: String) {
    ELAPSED("Same-boot elapsed time"),
    LEGACY_WALL("Earlier wall-clock estimate"),
    UNAVAILABLE("Unavailable")
}

enum class ChargeEndReason(val label: String) {
    FULL("Full"),
    UNPLUGGED("Unplugged"),
    INTERRUPTED("Observation interrupted"),
    LEGACY("End reason not recorded")
}
