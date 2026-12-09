package com.personal.sotwidget

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager

/** A short-lived snapshot for one refresh batch; never persist or reuse across batches. */
class WidgetRefreshData(context: Context) {
    private val app = context.applicationContext
    val battery: BatterySnapshot by lazy { BatteryMonitor.read(app).also { ChargeTracker.syncChargingState(app, it) } }
    val hasAccess by lazy { SotCalculator.hasUsageAccess(app) }
    val interactive by lazy { (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive }
    val today by lazy { if (hasAccess) SotCalculator.todayMillis(app) else 0L }
    private val totals = mutableMapOf<Int, Long>()
    fun sot(mode: Int): Long = if (!hasAccess) 0L else if (mode == WidgetPreferences.SINCE_MIDNIGHT) today
        else totals.getOrPut(mode) { SotCalculator.currentMillis(app, mode) }
    val week by lazy { if (hasAccess) runCatching { UsageAnalytics.weekly(app) }.getOrDefault(emptyList()) else emptyList() }
    val apps by lazy { if (hasAccess) runCatching { UsageAnalytics.topApps(app, 12) }.getOrDefault(emptyList()) else emptyList() }
    private val rings = mutableMapOf<Triple<Int, Int, Int>, Bitmap>()
    fun ring(accent: Int, progress: Float, theme: Int): Bitmap {
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        return rings.getOrPut(Triple(accent, percent, theme)) {
            SotWidgetRenderer.ringBitmap(accent, percent / 100f, theme)
        }
    }
}
