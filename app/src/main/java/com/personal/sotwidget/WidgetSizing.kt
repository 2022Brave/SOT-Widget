package com.personal.sotwidget

/** Estimate a conservative text budget; actual launcher dimensions and fonts vary. */
object WidgetSizing {
    data class Compact(val goal: Boolean, val battery: Boolean, val timerSp: Float)
    fun timerSp(width: Int, fontScale: Float, preferred: Float, chars: Int = 9): Float {
        val budget = if (width > 0) width else 110
        return (budget / (chars.coerceAtLeast(1) * .62f * fontScale.coerceAtLeast(1f))).coerceIn(14f, preferred.coerceAtLeast(14f))
    }
    fun compact(width: Int, height: Int, fontScale: Float, wantsGoal: Boolean, wantsBattery: Boolean): Compact {
        val w = if (width > 0) width else 110
        val scale = fontScale.coerceAtLeast(1f)
        var remaining = w - 22
        // If both are requested in a constrained width, prioritize factual battery level.
        val batteryBudget = if(wantsBattery) 45*scale else 0f
        val goal = wantsGoal && height >= 48 && remaining >= 44 + batteryBudget + 9 * .62f * 20 * scale
        if (goal) remaining -= 45
        val battery = wantsBattery && height >= 48 && remaining >= 45 * scale + 9 * .62f * 20 * scale
        if (battery) remaining -= (45 * scale).toInt()
        return Compact(goal, battery, timerSp(remaining, scale, if (w >= 290) 28f else 24f))
    }
    fun periodLabel(mode: Int, missingCharge: Boolean, narrow: Boolean): String = when {
        missingCharge -> if (narrow) "TODAY · NO CHARGE" else "TODAY · NO CHARGE DATA"
        !narrow -> SotCalculator.modeLabel(mode)
        mode == WidgetPreferences.SINCE_RESTART -> "SINCE RESTART"
        mode == WidgetPreferences.SINCE_FULL_CHARGE -> "SINCE CHARGE"
        else -> "TODAY"
    }
}
