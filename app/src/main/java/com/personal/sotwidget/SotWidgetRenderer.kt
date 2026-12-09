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
        // Only expanded cards request historical analytics. Share them across
        // responsive sizes and widget instances during this update.
        val week by lazy { if (hasAccess) runCatching { UsageAnalytics.weekly(context) }.getOrDefault(emptyList()) else emptyList() }
        val apps by lazy { if (hasAccess) runCatching { UsageAnalytics.topApps(context, 12) }.getOrDefault(emptyList()) else emptyList() }
        ids.forEach { id ->
            try {
            val theme = WidgetPreferences.theme(context, id)
            val accent = SotTheme.readableAccent(theme, WidgetPreferences.accent(context, id))
            val corner = WidgetPreferences.corner(context, id)
            val colors = SotTheme.colors(theme)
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
            if (kind == Kind.CARD) {
                val tier = DashboardWidget.tier(widthDp, heightDp)
                return DashboardWidget.render(context, id, tier, theme, accent, corner, mode,
                    hasAccess, missingCharge, sot, today, interactive, battery,
                    if (tier == DashboardWidget.Tier.EXPANDED) week else emptyList(),
                    if (tier == DashboardWidget.Tier.EXPANDED) apps else emptyList())
            }
            val spacious = widthDp >= 200
            val ringWide = kind == Kind.RING && widthDp >= 220 && heightDp in 1..155
            val ringExpanded = kind == Kind.RING && widthDp >= 180 && heightDp >= 185
            val selectedLayout = if (ringWide) R.layout.widget_sot_ring_wide else layout
            val views = RemoteViews(context.packageName, selectedLayout)
            // Use only documented RemoteViews ImageView operations here. Reflective
            // View.setAlpha / View.setBackgroundResource calls can fail while the
            // launcher applies the remote layout and cause "Couldn't add widget".
            views.setImageViewResource(R.id.widget_background, SotTheme.widgetBackground(theme, if (kind == Kind.COMPACT) WidgetPreferences.CORNER_PILL else corner))
            views.setInt(R.id.widget_background, "setImageAlpha",
                (WidgetPreferences.opacity(context, id) * 255 / 100).coerceIn(0, 255))
            views.setTextColor(R.id.period_label, accent)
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
            val timeSize = when (kind) {
                Kind.COMPACT -> if (spacious) 28f else if (widthDp in 1..135) 18f else 22f
                Kind.RING -> if (ringWide || ringExpanded) 30f else 22f
                else -> 24f
            }
            views.setTextViewTextSize(R.id.time_value, android.util.TypedValue.COMPLEX_UNIT_SP, timeSize)
            views.setTextViewTextSize(R.id.time_placeholder, android.util.TypedValue.COMPLEX_UNIT_SP, minOf(16f, timeSize))
            val progress = if (hasAccess) (today / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f) else 0f
            if (kind == Kind.COMPACT) {
                val showGoal = spacious && WidgetPreferences.showRing(context, id)
                val showBattery = spacious && WidgetPreferences.showBattery(context, id)
                views.setViewVisibility(R.id.snapshot_goal, if (showGoal) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.snapshot_battery, if (showBattery) View.VISIBLE else View.GONE)
                if (showGoal) {
                    views.setImageViewBitmap(R.id.snapshot_goal_ring, ringBitmap(accent, progress, theme))
                    views.setTextViewText(R.id.snapshot_goal_value, if (hasAccess) "${(progress * 100).toInt()}%" else "—")
                    views.setTextColor(R.id.snapshot_goal_value, colors.primary)
                    views.setContentDescription(R.id.snapshot_goal, "Daily eight-hour goal")
                }
                views.setTextViewText(R.id.snapshot_battery, if (battery.level in 0..100) "${battery.level}%" else "—")
                views.setTextColor(R.id.snapshot_battery, accent)
            }
            if (kind != Kind.COMPACT) {
                views.setImageViewBitmap(R.id.widget_ring, ringBitmap(accent, progress, theme))
                views.setContentDescription(R.id.widget_ring, if (hasAccess) "Daily screen-time goal: ${(progress * 100).toInt()} percent" else "Daily screen-time goal: usage access needed")
                if (kind == Kind.RING) {
                    val showRing = WidgetPreferences.showRing(context, id)
                    views.setViewVisibility(R.id.widget_ring_container, if (showRing) View.VISIBLE else View.GONE)
                    views.setViewVisibility(R.id.widget_goal_label, if (showRing) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.widget_ring_center, if (hasAccess) "${(progress * 100).toInt()}%" else "—")
                    views.setTextColor(R.id.widget_goal_label, colors.secondary)
                    views.setTextColor(R.id.widget_ring_center, colors.primary)
                    views.setTextViewText(R.id.widget_goal_label, "of 8h daily goal")
                    val showBattery = (ringExpanded || ringWide) && WidgetPreferences.showBattery(context, id)
                    views.setViewVisibility(R.id.ring_battery, if (showBattery) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.ring_battery, if (battery.level in 0..100) "Battery  ${battery.level}%" else "Battery  —")
                    views.setTextColor(R.id.ring_battery, accent)
                    views.setViewVisibility(R.id.ring_today, if (ringExpanded || ringWide) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.ring_today, if (hasAccess) "Today  " + SotCalculator.formattedTime(today) else "Usage access required")
                    views.setTextColor(R.id.ring_today, colors.secondary)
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
            val views = if (!supportedSizes.isNullOrEmpty()) {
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
    private fun ringBitmap(accent: Int, progress: Float, theme: Int): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = 22f
        val inset = stroke / 2f + 8f
        val bounds = RectF(inset, inset, size - inset, size - inset)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke
            color = if (theme == WidgetPreferences.LIGHT) 0x22334155 else 0x33FFFFFF
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
            color = accent
            // Solid, restrained ring without the former neon blur.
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
