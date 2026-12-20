package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews

object SotWidgetRenderer {
    enum class Kind { COMPACT, RING, CARD }
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, layout: Int, kind: Kind,
               data: WidgetRefreshData = WidgetRefreshData(context, ids.map { WidgetPreferences.trackingMode(context, it) }.toSet()),
               revisions: Map<Int, Long> = WidgetUpdater.revisions.begin(ids)) {
        if (ids.isEmpty()) return
        val provider = when (kind) {
            Kind.CARD -> SotCardWidgetProvider::class.java
            Kind.RING -> SotRingWidgetProvider::class.java
            Kind.COMPACT -> SotCompactWidgetProvider::class.java
        }
        fun publish(id: Int, views: RemoteViews) {
            WidgetUpdater.revisions.publish(id, revisions[id]) {
                if (manager.getAppWidgetInfo(id)?.provider == android.content.ComponentName(context, provider))
                    manager.updateAppWidget(id, views)
            }
        }
        val battery = data.battery
        val hasAccess = data.hasAccess
        val todayReading = data.today
        val today = todayReading.millis
        val fontScale = context.resources.configuration.fontScale
        ids.forEach { id ->
            try {
            val theme = WidgetPreferences.theme(context, id)
            val accent = SotTheme.readableAccent(theme, WidgetPreferences.accent(context, id))
            val corner = WidgetPreferences.corner(context, id)
            val colors = SotTheme.colors(theme)
            val mode = WidgetPreferences.trackingMode(context, id)
            val missingCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && WidgetPreferences.lastFullCharge(context) == 0L
            val unknownCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && !battery.observationAvailable
            val connectedCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && battery.observationAvailable && battery.plugged != 0
            val reading = if (missingCharge) todayReading else if (hasAccess && !connectedCharge && !unknownCharge) data.sot(mode) else ScreenTimeReading()
            val sot = reading.millis
            val interactive = reading.live
            val options = manager.getAppWidgetOptions(id)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val widthDp = if (minWidth > 0) minWidth else maxWidth
            val heightDp = if (minHeight > 0) minHeight else maxHeight
            fun createViews(widthDp: Int, heightDp: Int): RemoteViews {
            if (kind == Kind.CARD) {
                val tier = DashboardWidget.tier(widthDp, heightDp, fontScale)
                return DashboardWidget.render(context, id, tier, theme, accent, corner, mode,
                    hasAccess, missingCharge, sot, today, interactive, battery,
                    if (tier == DashboardWidget.Tier.EXPANDED) data.week else emptyList(),
                    if (tier == DashboardWidget.Tier.EXPANDED) data.apps else emptyList(), widthDp, heightDp, reading.complete)
            }
            val compact = WidgetSizing.compact(widthDp, heightDp, fontScale,
                WidgetPreferences.showRing(context, id), WidgetPreferences.showBattery(context, id))
            val ringWide = kind == Kind.RING && widthDp >= 220*fontScale.coerceAtLeast(1f) && heightDp in 102..155
            val ringExpanded = kind == Kind.RING && widthDp >= 180*fontScale.coerceAtLeast(1f) && heightDp >= 185*fontScale.coerceAtLeast(1f)
            val selectedLayout = if (ringWide) R.layout.widget_sot_ring_wide else layout
            val views = RemoteViews(context.packageName, WidgetTypography.layout(selectedLayout,WidgetPreferences.typography(context,id)))
            // Use only documented RemoteViews ImageView operations here. Reflective
            // View.setAlpha / View.setBackgroundResource calls can fail while the
            // launcher applies the remote layout and cause "Couldn't add widget".
            views.setImageViewResource(R.id.widget_background, SotTheme.widgetBackground(theme, if (kind == Kind.COMPACT) WidgetPreferences.CORNER_PILL else corner, WidgetPreferences.glassFinish(context, id)))
            views.setInt(R.id.widget_background, "setImageAlpha",
                (WidgetPreferences.opacity(context, id) * 255 / 100).coerceIn(0, 255))
            views.setTextColor(R.id.period_label, accent)
            views.setTextColor(R.id.time_value, colors.primary)
            views.setTextColor(R.id.time_placeholder, colors.primary)
            if (!hasAccess || connectedCharge || unknownCharge || sot == null) {
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime(), "%s", false)
                views.setViewVisibility(R.id.time_value, View.GONE)
                views.setViewVisibility(R.id.time_placeholder, View.VISIBLE)
                views.setTextViewText(R.id.time_placeholder, if (unknownCharge) "Unavailable" else if (connectedCharge) "Connected" else if (!hasAccess) "Access needed" else "No records")
            } else {
                views.setViewVisibility(R.id.time_value, View.VISIBLE)
                views.setViewVisibility(R.id.time_placeholder, View.GONE)
                views.setChronometer(R.id.time_value, SystemClock.elapsedRealtime() - sot, "%s", interactive)
            }
            views.setTextViewText(R.id.period_label, if (unknownCharge) "CHARGE STATE" else if (connectedCharge) "CURRENT CHARGE" else WidgetSizing.periodLabel(mode, hasAccess && missingCharge, widthDp < 220))
            views.setContentDescription(R.id.period_label, if (unknownCharge) "Charge state unavailable. Tap to change period." else if (connectedCharge) "Power connected. Since-charge screen time begins after unplugging. Tap to change period." else if (hasAccess && missingCharge) "Today's screen time, charge history unavailable. Tap to change period." else SotCalculator.modeLabel(mode) + (if (reading.millis != null && !reading.complete) ". Recorded history may be incomplete." else "") + ". Tap to change period.")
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
                Kind.COMPACT -> compact.timerSp
                Kind.RING -> WidgetSizing.timerSp(if (ringWide) widthDp - 110 else widthDp - 16, fontScale,
                    if (ringWide || ringExpanded) 30f else 24f)
                else -> 24f
            }
            views.setTextViewTextSize(R.id.time_value, android.util.TypedValue.COMPLEX_UNIT_SP,
                WidgetTypography.fit(timeSize,WidgetPreferences.typography(context,id)))
            views.setTextViewTextSize(R.id.time_placeholder, android.util.TypedValue.COMPLEX_UNIT_SP, minOf(16f, timeSize))
            val progress = if (today != null) (today / WidgetPreferences.goalMillis(context).toFloat()).coerceIn(0f, 1f) else 0f
            if (kind == Kind.COMPACT) {
                val showGoal = compact.goal
                val showBattery = compact.battery
                views.setViewVisibility(R.id.snapshot_goal, if (showGoal) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.snapshot_battery, if (showBattery) View.VISIBLE else View.GONE)
                if (showGoal) {
                    views.setImageViewBitmap(R.id.snapshot_goal_ring, data.ring(accent, progress, theme))
                    views.setTextViewText(R.id.snapshot_goal_value, if (today != null) "${(progress * 100).toInt()}%" else "—")
                    views.setTextColor(R.id.snapshot_goal_value, colors.primary)
                    views.setContentDescription(R.id.snapshot_goal, "Daily screen-time goal")
                }
                views.setTextViewText(R.id.snapshot_battery, if (battery.level in 0..100) "${battery.level}%" else "—")
                views.setTextColor(R.id.snapshot_battery, accent)
            }
            if (kind != Kind.COMPACT) {
                views.setImageViewBitmap(R.id.widget_ring, data.ring(accent, progress, theme))
                views.setContentDescription(R.id.widget_ring, if (today != null) "Daily screen-time goal: ${(progress * 100).toInt()} percent recorded" else "Daily screen-time goal unavailable")
                if (kind == Kind.RING) {
                    val showRing = WidgetPreferences.showRing(context, id)
                    views.setViewVisibility(R.id.widget_ring_container, if (showRing) View.VISIBLE else View.GONE)
                    views.setViewVisibility(R.id.widget_goal_label, if (showRing) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.widget_ring_center, if (today != null) "${(progress * 100).toInt()}%" else "—")
                    views.setTextColor(R.id.widget_goal_label, colors.secondary)
                    views.setTextColor(R.id.widget_ring_center, colors.primary)
                    views.setTextViewText(R.id.widget_goal_label, "of " + WidgetPreferences.goalLabel(context) + " daily goal")
                    val showBattery = (ringExpanded || ringWide) && WidgetPreferences.showBattery(context, id)
                    views.setViewVisibility(R.id.ring_battery, if (showBattery) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.ring_battery, if (battery.level in 0..100) "Battery  ${battery.level}%" else "Battery  —")
                    views.setTextColor(R.id.ring_battery, accent)
                    views.setViewVisibility(R.id.ring_today, if (ringExpanded || ringWide) View.VISIBLE else View.GONE)
                    views.setTextViewText(R.id.ring_today, if (today != null) "Today  " + SotCalculator.formattedTime(today) else if (!hasAccess) "Usage access required" else "No usage records")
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
            publish(id, views)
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
                    publish(id, fallback)
                } catch (fallbackError: Exception) {
                    Log.e("SotWidgetRenderer", "Safe fallback failed for widget $id.", fallbackError)
                }
            }
        }
    }
    internal fun ringBitmap(accent: Int, progress: Float, theme: Int): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = 16f
        val inset = 19f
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
        val inner = RectF(35f,35f,size-35f,size-35f)
        track.strokeWidth=3f
        for (i in 0 until 48) canvas.drawArc(inner,i*7.5f-90f,if(i%4==0) 3.2f else 1.6f,false,track)
        val value=progress.coerceIn(0f,1f)
        if(value>0f) {
            canvas.drawArc(bounds,-90f,360f*value,false,arc)
            val angle=Math.toRadians((360f*value-90f).toDouble())
            arc.style=Paint.Style.FILL
            arc.color=if(theme==WidgetPreferences.LIGHT) 0xFF20252C.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawCircle(size/2f+(size/2f-inset)*kotlin.math.cos(angle).toFloat(),
                size/2f+(size/2f-inset)*kotlin.math.sin(angle).toFloat(),3.5f,arc)
        }
        return bitmap
    }
}
