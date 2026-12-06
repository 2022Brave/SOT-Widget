package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews

object SotWidgetRenderer {
    enum class Kind { COMPACT, RING, CARD }

    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, layout: Int, kind: Kind) {
        ChargeTracker.syncCurrentState(context)
        val hasAccess = SotCalculator.hasUsageAccess(context)
        val mode = WidgetPreferences.trackingMode(context)
        val charging = mode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.isCharging(context)
        val missingCharge = mode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.lastCharge(context) == 0L && !charging
        val sot = if (hasAccess && !missingCharge && !charging) SotCalculator.currentMillis(context, mode) else 0L
        val today = if (hasAccess) SotCalculator.todayMillis(context) else 0L
        val accent = accentColor(WidgetPreferences.accent(context))
        val theme = WidgetPreferences.theme(context)
        val colors = palette(theme, accent)
        val interactive = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive

        ids.forEach { id ->
            val views = RemoteViews(context.packageName, layout)
            views.setInt(R.id.widget_root, "setBackgroundResource", backgroundFor(theme, WidgetPreferences.corner(context), kind))
            views.setTextColor(R.id.period_label, colors.accent)
            views.setTextColor(R.id.time_value, colors.primary)
            views.setTextColor(R.id.time_placeholder, colors.primary)

            if (!hasAccess || missingCharge || charging) {
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime(), "%s", false)
                views.setViewVisibility(R.id.time_value, View.GONE)
                views.setViewVisibility(R.id.time_placeholder, View.VISIBLE)
                views.setTextViewText(R.id.time_placeholder, when {
                    !hasAccess -> "Access needed"
                    charging -> "Charging"
                    else -> "—"
                })
            } else {
                views.setViewVisibility(R.id.time_value, View.VISIBLE)
                views.setViewVisibility(R.id.time_placeholder, View.GONE)
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime() - sot, "%s", interactive)
            }

            views.setTextViewText(R.id.period_label, SotCalculator.modeLabel(mode).uppercase())
            if (kind == Kind.CARD) {
                val options = manager.getAppWidgetOptions(id)
                val availableWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val availableHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                val narrow = availableWidth in 1..279
                val short = availableHeight in 1..134
                // Keep the information hierarchy intact while removing elements that cannot breathe.
                views.setViewVisibility(R.id.widget_ring, if (narrow || short) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_cycle, if (narrow || short) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_refresh, if (narrow || short) View.GONE else View.VISIBLE)
                views.setTextViewTextSize(R.id.time_value, android.util.TypedValue.COMPLEX_UNIT_SP, if (narrow) 21f else 24f)
                views.setTextViewTextSize(R.id.time_placeholder, android.util.TypedValue.COMPLEX_UNIT_SP, if (narrow) 21f else 24f)
                views.setTextColor(R.id.widget_title, colors.primary)
                views.setTextColor(R.id.widget_status, Color.rgb(34, 197, 94))
                views.setTextColor(R.id.today_metric, colors.secondary)
                views.setTextColor(R.id.period_metric, colors.secondary)
                val pill = when (theme) {
                    WidgetPreferences.LIGHT -> R.drawable.bg_widget_pill_light
                    WidgetPreferences.LIQUID_GLASS -> R.drawable.bg_widget_pill_glass
                    WidgetPreferences.NEO_PIXEL -> R.drawable.bg_widget_neo_pixel_pill
                    WidgetPreferences.LUMINOUS -> R.drawable.bg_widget_luminous_pill
                    else -> R.drawable.bg_widget_pill_amoled
                }
                views.setInt(R.id.widget_status, "setBackgroundResource", pill)
                views.setInt(R.id.widget_cycle, "setBackgroundResource", pill)
                views.setInt(R.id.widget_refresh, "setBackgroundResource", pill)
                val sinceMode = if (mode == WidgetPreferences.SINCE_RESTART) WidgetPreferences.SINCE_RESTART else WidgetPreferences.SINCE_LAST_CHARGE
                val sinceLabel = if (sinceMode == WidgetPreferences.SINCE_RESTART) "Since Boot" else "Since Charge"
                val sinceValue = when {
                    sinceMode == WidgetPreferences.SINCE_LAST_CHARGE && charging -> "Charging"
                    sinceMode == WidgetPreferences.SINCE_LAST_CHARGE && missingCharge -> "—"
                    else -> SotCalculator.formattedTime(if (hasAccess) SotCalculator.currentMillis(context, sinceMode) else 0L)
                }
                views.setTextViewText(R.id.today_metric, "Today  " + SotCalculator.formattedTime(today))
                views.setTextViewText(R.id.period_metric, sinceLabel + "  " + sinceValue)

                val battery = BatteryIntelligence.recordSample(context)
                val batteryPower = battery.powerWatts?.let { String.format(java.util.Locale.getDefault(), "%.1fW", it) } ?: "—"
                val batteryVoltage = if (battery.voltageMv > 0) String.format(java.util.Locale.getDefault(), "%.1fV", battery.voltageMv / 1000f) else "—"
                val batteryLevel = if (battery.level >= 0) "${battery.level}%" else "—"
                val batteryTemp = battery.temperatureC?.let { String.format(java.util.Locale.getDefault(), "%.0f°C", it) } ?: "—"
                val currentPeak = if (battery.isCharging) BatteryIntelligence.peakThisSession(context) else BatteryIntelligence.peakLastSession(context)
                val peakEver = BatteryIntelligence.peakEver(context)
                val peakText = if (peakEver > 0f) String.format(java.util.Locale.getDefault(), "%.1fW", peakEver) else "—"
                val sessionText = if (currentPeak > 0f) String.format(java.util.Locale.getDefault(), "%.1fW", currentPeak) else "—"
                views.setTextViewText(R.id.battery_metric, "BATTERY $batteryLevel  ·  ${if (battery.isCharging) batteryPower else "ON BATTERY"}  ·  $batteryVoltage  ·  $batteryTemp")
                views.setTextViewText(R.id.battery_peak_metric, "PEAK $peakText  ·  SESSION $sessionText")
                views.setTextColor(R.id.battery_metric, colors.secondary)
                views.setTextColor(R.id.battery_peak_metric, colors.secondary)
                val cycle = Intent(context, SotCardWidgetProvider::class.java).setAction(BaseSotWidgetProvider.ACTION_CYCLE_MODE)
                val cyclePending = PendingIntent.getBroadcast(context, id + 10000, cycle, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_cycle, cyclePending)
                val refresh = Intent(context, SotCardWidgetProvider::class.java).setAction(BaseSotWidgetProvider.ACTION_REFRESH)
                val refreshPending = PendingIntent.getBroadcast(context, id + 20000, refresh, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)
            }

            val progress = if (hasAccess && !missingCharge && !charging) (today / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f) else 0f
            if (kind != Kind.COMPACT) {
                val options = manager.getAppWidgetOptions(id)
                val density = context.resources.displayMetrics.density
                val widthPx = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 180) * density).toInt()
                val heightPx = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180) * density).toInt()
                val ringSize = maxOf(384, minOf(768, maxOf(widthPx, heightPx)))
                views.setImageViewBitmap(R.id.widget_ring, ringBitmap(accent, progress, theme, ringSize))
                if (kind == Kind.RING) {
                    views.setTextColor(R.id.widget_goal_label, colors.secondary)
                    views.setTextColor(R.id.widget_ring_center, colors.primary)
                }
            }

            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, openPending)
            manager.updateAppWidget(id, views)
        }
    }

    private data class Palette(val accent: Int, val primary: Int, val secondary: Int)
    private fun palette(theme: Int, accent: Int) = when (theme) {
        WidgetPreferences.LIGHT -> Palette(accent, Color.rgb(15, 23, 42), Color.rgb(71, 85, 105))
        WidgetPreferences.LIQUID_GLASS -> Palette(accent, Color.WHITE, Color.rgb(235, 242, 248))
        WidgetPreferences.NEO_PIXEL -> Palette(Color.rgb(93, 255, 214), Color.rgb(235, 255, 249), Color.rgb(120, 174, 163))
        WidgetPreferences.LUMINOUS -> Palette(accent, Color.WHITE, Color.rgb(222, 211, 239))
        else -> Palette(accent, Color.WHITE, Color.rgb(170, 180, 190))
    }

    private fun backgroundFor(theme: Int, corner: Int, kind: Kind): Int {
        if (kind == Kind.COMPACT) return when (theme) {
            WidgetPreferences.LIGHT -> R.drawable.bg_widget_light_pill
            WidgetPreferences.LIQUID_GLASS -> R.drawable.bg_widget_liquid_glass_pill
            WidgetPreferences.NEO_PIXEL -> R.drawable.bg_widget_neo_pixel_pill
            WidgetPreferences.LUMINOUS -> R.drawable.bg_widget_luminous_pill
            else -> R.drawable.bg_widget_amoled_pill
        }
        return when (theme) {
            WidgetPreferences.LIGHT -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_light_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_light_pill
                else -> R.drawable.bg_widget_light_rounded
            }
            WidgetPreferences.LIQUID_GLASS -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_liquid_glass_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_liquid_glass_pill
                else -> R.drawable.bg_widget_liquid_glass_rounded
            }
            WidgetPreferences.NEO_PIXEL -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_neo_pixel_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_neo_pixel_pill
                else -> R.drawable.bg_widget_neo_pixel_rounded
            }
            WidgetPreferences.LUMINOUS -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_luminous_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_luminous_pill
                else -> R.drawable.bg_widget_luminous_rounded
            }
            else -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_amoled_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_amoled_pill
                else -> R.drawable.bg_widget_amoled_rounded
            }
        }
    }

    private fun accentColor(choice: Int): Int = when (choice) {
        WidgetPreferences.ACCENT_EMERALD -> Color.rgb(52, 211, 153)
        WidgetPreferences.ACCENT_VIOLET -> Color.rgb(167, 139, 250)
        WidgetPreferences.ACCENT_AMBER -> Color.rgb(251, 191, 36)
        else -> Color.rgb(0, 217, 245)
    }

    private fun ringBitmap(accent: Int, progress: Float, theme: Int, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = 22f
        val inset = stroke / 2f + 8f
        val bounds = RectF(inset, inset, size - inset, size - inset)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = if (theme == WidgetPreferences.LIGHT) 0x22334155 else 0x33FFFFFF
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            shader = SweepGradient(size / 2f, size / 2f,
                intArrayOf(blend(accent, Color.WHITE, 0.28f), accent, blend(accent, Color.BLACK, 0.3f), blend(accent, Color.WHITE, 0.28f)),
                floatArrayOf(0f, 0.36f, 0.72f, 1f))
            setShadowLayer(18f, 0f, 0f, accent)
        }
        canvas.drawArc(bounds, 0f, 360f, false, track)
        canvas.drawArc(bounds, -90f, 360f * progress, false, arc)
        return bitmap
    }

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        )
    }
}