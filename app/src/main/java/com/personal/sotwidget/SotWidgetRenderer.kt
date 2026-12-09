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
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import java.util.Locale

object SotWidgetRenderer {
    enum class Kind { COMPACT, RING, CARD }
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, layout: Int, kind: Kind) {
        ChargeTracker.syncChargingState(context)
        val battery = BatteryMonitor.read(context)
        val hasAccess = SotCalculator.hasUsageAccess(context)
        val today = if (hasAccess) SotCalculator.todayMillis(context) else 0L
        val interactive = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        ids.forEach { id ->
            try {
            val theme = WidgetPreferences.theme(context, id)
            val accent = accentColor(WidgetPreferences.accent(context, id))
            val corner = WidgetPreferences.corner(context, id)
            val colors = palette(theme, accent)
            val mode = WidgetPreferences.trackingMode(context, id)
            val missingCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && WidgetPreferences.lastFullCharge(context) == 0L
            val sot = if (hasAccess && !missingCharge) SotCalculator.currentMillis(context, mode) else 0L
            val options = manager.getAppWidgetOptions(id)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val widthDp = maxOf(minWidth, maxWidth)
            val heightDp = maxOf(minHeight, maxHeight)
            fun createViews(widthDp: Int, heightDp: Int): RemoteViews {
            // Choose the horizontal dashboard only when this concrete size is short and wide.
            val selectedLayout = if (kind == Kind.CARD && widthDp >= 230 && heightDp in 1..115)
                R.layout.widget_sot_wide else layout
            val views = RemoteViews(context.packageName, selectedLayout)
            // Use only documented RemoteViews ImageView operations here. Reflective
            // View.setAlpha / View.setBackgroundResource calls can fail while the
            // launcher applies the remote layout and cause "Couldn't add widget".
            views.setImageViewResource(R.id.widget_background, backgroundFor(theme, corner, kind))
            views.setInt(R.id.widget_background, "setImageAlpha",
                (WidgetPreferences.opacity(context, id) * 255 / 100).coerceIn(0, 255))
            views.setTextColor(R.id.period_label, colors.accent)
            views.setTextColor(R.id.time_value, colors.primary)
            views.setTextColor(R.id.time_placeholder, colors.primary)
            if (!hasAccess || missingCharge) {
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime(), "%s", false)
                views.setViewVisibility(R.id.time_value, View.GONE)
                views.setViewVisibility(R.id.time_placeholder, View.VISIBLE)
                views.setTextViewText(R.id.time_placeholder, if (!hasAccess) "Access needed" else "—")
            } else {
                views.setViewVisibility(R.id.time_value, View.VISIBLE)
                views.setViewVisibility(R.id.time_placeholder, View.GONE)
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime() - sot, "%s", interactive)
            }
            views.setTextViewText(R.id.period_label, SotCalculator.modeLabel(mode))
            // The period label is the compact, always-visible control on every widget size.
            // Tapping it cycles only this widget through its three tracking periods.
            val cycleProvider = when (kind) {
                Kind.CARD -> SotCardWidgetProvider::class.java
                Kind.RING -> SotRingWidgetProvider::class.java
                Kind.COMPACT -> SotCompactWidgetProvider::class.java
            }
            val cycle = Intent(context, cycleProvider).setAction(BaseSotWidgetProvider.ACTION_CYCLE_MODE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            val cyclePending = PendingIntent.getBroadcast(context, id + 10000, cycle, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.period_label, cyclePending)
            if (kind == Kind.CARD) {
                // Launcher options are reported in dp. Use the actual resize envelope
                // to keep the 4x1 horizontal layout distinct from the 4x2 dashboard.
                val compact = widthDp in 1..179
                val wide = selectedLayout == R.layout.widget_sot_wide
                val short = heightDp in 1..99 && !wide
                val tightWide = wide && heightDp in 1..100
                val reduced = compact || short
                val showBattery = WidgetPreferences.showBattery(context, id)
                val showRing = WidgetPreferences.showRing(context, id)
                views.setViewVisibility(R.id.widget_ring, if (reduced || !showRing) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_cycle, if (reduced) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_refresh, if (reduced) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_status, if (showBattery) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.battery_summary, if (short || !showBattery) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.battery_detail, if (reduced || !showBattery) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.battery_extra, if (short || tightWide || !showBattery) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.today_metric, if (short || tightWide) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.period_metric, if (short || tightWide) View.GONE else View.VISIBLE)
                views.setTextViewTextSize(R.id.time_value, android.util.TypedValue.COMPLEX_UNIT_SP, if (compact || wide) 21f else 27f)
                views.setTextViewTextSize(R.id.time_placeholder, android.util.TypedValue.COMPLEX_UNIT_SP, if (compact || wide) 21f else 27f)
                views.setTextColor(R.id.widget_title, colors.primary)
                views.setTextColor(R.id.widget_timer_caption, colors.secondary)
                views.setTextColor(R.id.widget_status, Color.rgb(34, 197, 94))
                views.setTextColor(R.id.today_metric, colors.secondary)
                views.setTextColor(R.id.period_metric, colors.secondary)
                views.setTextColor(R.id.battery_summary, colors.accent)
                views.setTextColor(R.id.battery_detail, colors.secondary)
                views.setTextColor(R.id.battery_extra, colors.secondary)
                // Keep pill surfaces defined in XML; do not mutate view backgrounds
                // through reflective RemoteViews method dispatch.
                val sinceMode = if (mode == WidgetPreferences.SINCE_RESTART) WidgetPreferences.SINCE_RESTART else WidgetPreferences.SINCE_FULL_CHARGE
                val sinceLabel = if (sinceMode == WidgetPreferences.SINCE_RESTART) "Since Boot" else "Since Charge"
                val sinceValue = if (sinceMode == WidgetPreferences.SINCE_FULL_CHARGE && WidgetPreferences.lastFullCharge(context) == 0L) "—"
                    else SotCalculator.formattedTime(if (hasAccess) SotCalculator.currentMillis(context, sinceMode) else 0L)
                views.setTextViewText(R.id.today_metric, "Today  " + SotCalculator.formattedTime(today))
                views.setTextViewText(R.id.period_metric, sinceLabel + "  " + sinceValue)
                val line = (if (battery.status == android.os.BatteryManager.BATTERY_STATUS_CHARGING)
                    "CHARGING " + String.format(Locale.US, "%.1fW", battery.powerW)
                else if (battery.plugged != 0) "PLUGGED · " + battery.level + "%"
                else "BATTERY " + battery.level + "%") +
                    " · PEAK " + String.format(Locale.US, "%.1fW", ChargeTracker.peakEver(context))
                views.setTextViewText(R.id.battery_summary, line)
                val current = if (battery.currentUa == -1) "CURRENT n/a" else String.format(Locale.US, "%.0fmA", battery.currentMa)
                views.setTextViewText(R.id.battery_detail,
                    String.format(Locale.US, "%.2fV", battery.voltageV) + " · " + current +
                        " · SESSION PEAK " + String.format(Locale.US, "%.1fW", ChargeTracker.currentSessionPeak(context)))
                val cycles = if (battery.cycleCount >= 0) "${battery.cycleCount} HW" else
                    String.format(Locale.US, "%.1f EST", ChargeTracker.estimatedEquivalentCycles(context))
                val temperature = if (battery.temperatureC > 0f)
                    String.format(Locale.US, "%.1f°C", battery.temperatureC) else "TEMP n/a"
                views.setTextViewText(R.id.battery_extra,
                    temperature + " · HEALTH " + BatteryMonitor.healthLabel(battery.health).uppercase(Locale.US) +
                        " · CYCLES " + cycles)
                val chargeStatus = when (battery.status) {
                    android.os.BatteryManager.BATTERY_STATUS_CHARGING -> "● CHARGING"
                    android.os.BatteryManager.BATTERY_STATUS_FULL -> "● FULL"
                    android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "● PLUGGED · IDLE"
                    else -> if (battery.plugged != 0) "● PLUGGED" else "● ON BATTERY"
                }
                views.setTextViewText(R.id.widget_status, chargeStatus)
                val refresh = Intent(context, SotCardWidgetProvider::class.java).setAction(BaseSotWidgetProvider.ACTION_REFRESH)
                val refreshPending = PendingIntent.getBroadcast(context, id + 20000, refresh, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)
                views.setOnClickPendingIntent(R.id.widget_cycle, cyclePending)
            }
            val progress = if (hasAccess) (today / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f) else 0f
            if (kind != Kind.COMPACT) {
                views.setImageViewBitmap(R.id.widget_ring, ringBitmap(colors.accent, progress, theme))
                views.setContentDescription(R.id.widget_ring, if (hasAccess) "Daily screen-time goal: ${(progress * 100).toInt()} percent" else "Daily screen-time goal: usage access needed")
                if (kind == Kind.RING) {
                    val showRing = WidgetPreferences.showRing(context, id)
                    views.setViewVisibility(R.id.widget_ring_container, if (showRing) View.VISIBLE else View.GONE)
                    views.setViewVisibility(R.id.widget_goal_label, if (showRing) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.widget_ring_center, if (hasAccess) "${(progress * 100).toInt()}%" else "—")
                    views.setTextColor(R.id.widget_goal_label, colors.secondary)
                    views.setTextColor(R.id.widget_ring_center, colors.primary)
                }
            }
            val open = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
            val pending = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, pending)
                return views
            }
            // Android 12+ launchers can provide the actual supported widget sizes.
            // Build one complete RemoteViews per size so the launcher can select the
            // correct 4x1 horizontal or taller dashboard without guessing from a range.
            val supportedSizes = options.getParcelableArrayList<android.util.SizeF>(
                AppWidgetManager.OPTION_APPWIDGET_SIZES
            )
            val views = if (kind == Kind.CARD && !supportedSizes.isNullOrEmpty()) {
                val responsive = LinkedHashMap<android.util.SizeF, RemoteViews>()
                supportedSizes.distinct().take(16).forEach { size ->
                    responsive[size] = createViews(size.width.toInt(), size.height.toInt())
                }
                RemoteViews(responsive)
            } else {
                createViews(widthDp, heightDp)
            }
            manager.updateAppWidget(id, views)
            } catch (error: Exception) {
                Log.e("SotWidgetRenderer", "Widget $id failed to render; applying safe fallback.", error)
                try {
                    val fallback = RemoteViews(context.packageName, R.layout.widget_sot_fallback)
                    fallback.setTextViewText(R.id.widget_fallback_message, "SOT Widget · Tap to open")
                    val open = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pending = PendingIntent.getActivity(
                        context, id, open,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    fallback.setOnClickPendingIntent(R.id.widget_fallback_root, pending)
                    manager.updateAppWidget(id, fallback)
                } catch (fallbackError: Exception) {
                    Log.e("SotWidgetRenderer", "Safe fallback failed for widget $id.", fallbackError)
                }
            }
        }
    }
    private data class Palette(val accent: Int, val primary: Int, val secondary: Int)
    private fun palette(theme: Int, accent: Int) = when (theme) {
        WidgetPreferences.LIGHT -> Palette(when (accent) {
            Color.rgb(52, 211, 153) -> 0xFF087A54.toInt()
            Color.rgb(167, 139, 250) -> 0xFF6546BC.toInt()
            Color.rgb(251, 191, 36) -> 0xFF895900.toInt()
            else -> 0xFF006B80.toInt()
        }, Color.rgb(15, 23, 42), Color.rgb(71, 85, 105))
        WidgetPreferences.LIQUID_GLASS -> Palette(accent, Color.WHITE, Color.rgb(235, 242, 248))
        else -> Palette(accent, Color.WHITE, Color.rgb(170, 180, 190))
    }
    private fun backgroundFor(theme: Int, corner: Int, kind: Kind): Int {
        if (kind == Kind.COMPACT) return when (theme) {
            WidgetPreferences.LIGHT -> R.drawable.bg_widget_light_pill
            WidgetPreferences.LIQUID_GLASS -> R.drawable.bg_widget_liquid_glass_pill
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
            else -> when (corner) {
                WidgetPreferences.CORNER_SOFT -> R.drawable.bg_widget_amoled_soft
                WidgetPreferences.CORNER_PILL -> R.drawable.bg_widget_amoled_pill
                else -> R.drawable.bg_widget_amoled_rounded
            }
        }
    }
    private fun accentColor(choice: Int) = when (choice) {
        WidgetPreferences.ACCENT_EMERALD -> Color.rgb(52, 211, 153)
        WidgetPreferences.ACCENT_VIOLET -> Color.rgb(167, 139, 250)
        WidgetPreferences.ACCENT_AMBER -> Color.rgb(251, 191, 36)
        else -> Color.rgb(0, 217, 245)
    }
    private fun ringBitmap(accent: Int, progress: Float, theme: Int): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = 17f
        val inset = stroke / 2f + 8f
        val bounds = RectF(inset, inset, size - inset, size - inset)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke
            color = if (theme == WidgetPreferences.LIGHT) 0x22334155 else 0x33FFFFFF
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
            shader = SweepGradient(size / 2f, size / 2f,
                intArrayOf(blend(accent, Color.WHITE, .28f), accent, blend(accent, Color.BLACK, .3f), blend(accent, Color.WHITE, .28f)),
                floatArrayOf(0f, .36f, .72f, 1f))
            if (theme != WidgetPreferences.LIGHT) setShadowLayer(9f, 0f, 0f, accent)
        }
        canvas.drawArc(bounds, 0f, 360f, false, track)
        if (progress > 0f) canvas.drawArc(bounds, -90f, 360f * progress, false, arc)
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
