package com.personal.sotwidget

import android.content.Context
import android.graphics.Bitmap

/** A short-lived snapshot for one refresh batch; never persist or reuse across batches. */
class WidgetRefreshData(context: Context, private val requestedModes: Set<Int> = setOf(WidgetPreferences.SINCE_MIDNIGHT)) {
    private val app = context.applicationContext
    val battery: BatterySnapshot by lazy {
        val raw = BatteryMonitor.read(app)
        ChargeTracker.syncChargingState(app, raw)
        ChargeTracker.presentationSnapshot(app, raw)
    }
    val hasAccess by lazy { SotCalculator.hasUsageAccess(app) }
    private val totals by lazy {
        val modes = (requestedModes + WidgetPreferences.SINCE_MIDNIGHT).filter {
            it != WidgetPreferences.SINCE_FULL_CHARGE || (battery.observationAvailable && battery.plugged == 0)
        }.toSet()
        SotCalculator.readings(app, modes).toMutableMap()
    }
    val wallNow by lazy { System.currentTimeMillis() }
    private data class BitmapKey(val name: String, val args: List<Int>)
    private val bitmaps = mutableMapOf<BitmapKey, Bitmap>()
    internal fun cachedBitmap(name: String, vararg args: Int, draw: () -> Bitmap): Bitmap =
        bitmaps.getOrPut(BitmapKey(name, args.toList()), draw)
    val today by lazy { sot(WidgetPreferences.SINCE_MIDNIGHT) }
    fun sot(mode: Int): ScreenTimeReading = if (!hasAccess) ScreenTimeReading()
        else totals.getOrPut(mode) { SotCalculator.currentReading(app, mode) }
    val week by lazy { if (hasAccess) runCatching { UsageAnalytics.weekly(app) }.getOrDefault(emptyList()) else emptyList() }
    val apps by lazy { if (hasAccess) runCatching { UsageAnalytics.topApps(app, 12) }.getOrDefault(emptyList()) else emptyList() }
    private val chargingArt = mutableMapOf<Triple<ChargingStyle, Int, Int>, Bitmap>()
    fun chargingArtwork(style: ChargingStyle, theme: Int, accent: Int): Bitmap =
        chargingArt.getOrPut(Triple(style, theme, accent)) {
            Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888).also {
                ChargeArtwork(SotTheme.colors(theme), accent).draw(android.graphics.Canvas(it), 220f, 220f,
                    style, ChargingReading.from(battery), 0f, 0f)
            }
        }
    private val rings = mutableMapOf<Triple<Int, Int, Int>, Bitmap>()
    fun ring(accent: Int, progress: Float, theme: Int): Bitmap {
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        return rings.getOrPut(Triple(accent, percent, theme)) {
            SotWidgetRenderer.ringBitmap(accent, percent / 100f, theme)
        }
    }
}
