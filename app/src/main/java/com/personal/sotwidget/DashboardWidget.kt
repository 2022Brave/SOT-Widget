package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.util.Locale

object DashboardWidget {
    enum class Tier { SMALL, STANDARD, EXPANDED }
    internal fun tier(width: Int, height: Int, fontScale: Float = 1f): Tier {
        val scale=fontScale.coerceAtLeast(1f)
        return when {
            width >= 250*scale && height >= 290*scale -> Tier.EXPANDED
            width >= 230*scale && height >= 158*scale -> Tier.STANDARD
            else -> Tier.SMALL
        }
    }

    internal fun trendHeight(height:Int,fontScale:Float):Int =
        (height-(220*fontScale.coerceAtLeast(1f)).toInt()).coerceIn(0,100)
    fun render(context: Context, id: Int, tier: Tier, theme: Int, accent: Int, corner: Int,
               mode: Int, hasAccess: Boolean, missingCharge: Boolean, sot: Long?, today: Long?,
               interactive: Boolean, battery: BatterySnapshot, week: List<DailySot>,
               apps: List<AppSot>, width: Int = 300, height: Int = 350, complete: Boolean = true): RemoteViews {
        val colors = SotTheme.colors(theme)
        val layout = when (tier) {
            Tier.SMALL -> R.layout.widget_dashboard_small
            Tier.STANDARD -> R.layout.widget_dashboard_standard
            Tier.EXPANDED -> R.layout.widget_dashboard_expanded
        }
        val v = RemoteViews(context.packageName, WidgetTypography.layout(layout,WidgetPreferences.typography(context,id)))
        fun text(view: Int, value: String, color: Int = colors.primary) {
            v.setTextViewText(view, value)
            v.setTextColor(view, color)
        }
        fun activity(view: Int, tab: Int) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_tab", tab)
                data = android.net.Uri.parse("sotwidget://dashboard/$id/tab/$tab")
            }
            v.setOnClickPendingIntent(view, PendingIntent.getActivity(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        fun action(view: Int, name: String, selection: Int = -1) {
            val intent = Intent(context, SotCardWidgetProvider::class.java).apply {
                this.action = name
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(BaseSotWidgetProvider.EXTRA_MODE, selection)
                data = android.net.Uri.parse("sotwidget://dashboard/$id/action/$view")
            }
            v.setOnClickPendingIntent(view, PendingIntent.getBroadcast(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        v.setImageViewResource(R.id.widget_background, SotTheme.widgetBackground(theme, corner, WidgetPreferences.glassFinish(context, id)))
        v.setInt(R.id.widget_background, "setImageAlpha", WidgetPreferences.opacity(context, id) * 255 / 100)
        text(R.id.period_label, SotCalculator.modeLabel(mode), accent)
        action(R.id.period_label, BaseSotWidgetProvider.ACTION_CYCLE_MODE)
        v.setTextColor(R.id.time_value, colors.primary)
        v.setTextColor(R.id.time_placeholder, colors.primary)
        val unknownCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && !battery.observationAvailable
        val connectedCharge = mode == WidgetPreferences.SINCE_FULL_CHARGE && battery.observationAvailable && battery.plugged != 0
        // Retain a useful live daily timer when the selected charge boundary is missing.
        val displayedSot = if (missingCharge) today else sot
        val available = hasAccess && !connectedCharge && !unknownCharge && displayedSot != null
        if (unknownCharge) text(R.id.period_label, "CHARGE STATE", accent)
        else if (connectedCharge) text(R.id.period_label, "CURRENT CHARGE", accent)
        else if (hasAccess && missingCharge) text(R.id.period_label, "TODAY · NO CHARGE DATA", accent)
        if (available && !complete) v.setContentDescription(R.id.period_label, "Recorded screen-on time; history may be incomplete. Tap to change period.")
        v.setViewVisibility(R.id.time_value, if (available) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.time_placeholder, if (available) View.GONE else View.VISIBLE)
        v.setChronometer(R.id.time_value, SystemClock.elapsedRealtime() - if (available) displayedSot ?: 0L else 0L, "%s", available && interactive)
        text(R.id.time_placeholder, if (unknownCharge) "Unavailable" else if (connectedCharge) "Connected" else if (!hasAccess) "Grant access" else "No records")
        val fontScale = context.resources.configuration.fontScale
        val showBattery = WidgetPreferences.showBattery(context, id) && (width <= 0 || width >= (200 * fontScale.coerceAtLeast(1f)).toInt())
        val showGoal = WidgetPreferences.showRing(context, id) && (height <= 0 || height >= 82 * fontScale.coerceAtLeast(1f))
        val timerWidth = (if (width > 0) width else 260) - (if (showBattery) 92 else 24)
        v.setTextViewTextSize(R.id.time_value, android.util.TypedValue.COMPLEX_UNIT_SP,
            WidgetTypography.fit(WidgetSizing.timerSp(timerWidth, fontScale, if (tier == Tier.SMALL) 26f else 34f),
                WidgetPreferences.typography(context,id)))
        val progress = if (today != null) (today / WidgetPreferences.goalMillis(context).toFloat()).coerceIn(0f, 1f) else 0f
        v.setViewVisibility(R.id.dashboard_battery, if (showBattery) View.VISIBLE else View.GONE)
        text(R.id.dashboard_battery_value, if (battery.level in 0..100) "${battery.level}%" else "—", accent)
        text(R.id.dashboard_battery_label, if (!battery.observationAvailable) "State unknown" else if (battery.plugged != 0) "Plugged in" else "Battery", colors.secondary)
        v.setContentDescription(R.id.dashboard_battery, if (battery.level in 0..100) "Battery ${battery.level} percent. Open battery insights." else "Battery level unavailable. Open battery insights.")
        v.setViewVisibility(R.id.dashboard_goal, if (showGoal) View.VISIBLE else View.GONE)
        text(R.id.dashboard_goal_label, if (today != null) "${(progress * 100).toInt()}% of ${WidgetPreferences.goalLabel(context)} goal" else "Goal unavailable", colors.secondary)
        v.setImageViewBitmap(R.id.dashboard_goal_bar, bars(listOf(progress), accent, colors.border, 320, 12))
        activity(R.id.widget_root, 0)
        activity(R.id.dashboard_battery, 3)
        action(R.id.widget_refresh, BaseSotWidgetProvider.ACTION_REFRESH)
        v.setTextColor(R.id.widget_refresh, accent)
        if (tier != Tier.SMALL) {
            for ((view, pair) in listOf(R.id.dashboard_today_filter to (WidgetPreferences.SINCE_MIDNIGHT to "Today"),
                R.id.dashboard_charge_filter to (WidgetPreferences.SINCE_FULL_CHARGE to "Charge"),
                R.id.dashboard_boot_filter to (WidgetPreferences.SINCE_RESTART to "Restart"))) {
                text(view, pair.second, if (mode == pair.first) accent else colors.secondary)
                v.setContentDescription(view, pair.second + if (mode == pair.first) ", selected" else ", change period")
                action(view, BaseSotWidgetProvider.ACTION_SET_MODE, pair.first)
            }
        }
        if (tier == Tier.EXPANDED) {
            text(R.id.dashboard_chart_title, "LAST 7 DAYS", colors.secondary)
            val recorded = week.mapNotNull { it.millis }
            val totalLabel = if (recorded.isEmpty()) "No usage data" else
                (if (week.any { !it.complete || it.millis == null }) "Recorded: " else "") + SotCalculator.formattedTime(recorded.sum())
            text(R.id.dashboard_chart_total, totalLabel, colors.primary)
            val maximum = recorded.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            val fractions = week.map { (it.millis ?: 0L).toFloat() / maximum }
            // Short expanded sizes prioritize at least one complete app row over a cramped chart.
            val focus=WidgetPreferences.dashboardFocus(context,id)
            val showTrends=focus!=WidgetPreferences.DASHBOARD_APPS
            val showApps=focus!=WidgetPreferences.DASHBOARD_TRENDS
            val chartHeight=if(showApps) 48 else trendHeight(height,fontScale)
            val showChart = showTrends && week.isNotEmpty() && chartHeight>=40 &&
                (!showApps || height >= 350 * fontScale.coerceAtLeast(1f) || apps.isEmpty())
            v.setViewVisibility(R.id.dashboard_chart_title,if(showTrends) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.dashboard_chart_total,if(showTrends) View.VISIBLE else View.GONE)
            if(!showApps && showChart) v.setViewLayoutHeight(R.id.dashboard_chart,chartHeight.toFloat(),android.util.TypedValue.COMPLEX_UNIT_DIP)
            v.setViewVisibility(R.id.dashboard_chart, if (showChart) View.VISIBLE else View.GONE)
            if (showChart) v.setImageViewBitmap(R.id.dashboard_chart, labeledWeek(week, fractions, accent, colors,
                if(showApps) 100 else (480f*chartHeight/(width-24).coerceAtLeast(120)).toInt().coerceIn(100,300)))
            v.setContentDescription(R.id.dashboard_chart, if (week.isEmpty()) "No usage data" else
                week.joinToString(", ") { it.label + " " + it.display + if (it.millis != null && !it.complete) " (partial)" else "" })
            v.setViewVisibility(R.id.dashboard_chart_days, View.GONE)
            text(R.id.dashboard_apps_title, "RECORDED APPS · 7D", colors.secondary)
            v.setContentDescription(R.id.dashboard_apps_title, "Recorded foreground app time over seven local dates. Incomplete observations may be missing.")
            v.setContentDescription(R.id.dashboard_chart_total, "Weekly recorded screen time. Open app analytics.")
            text(R.id.dashboard_apps, if (hasAccess) "No recorded app time" else "Usage access required", colors.secondary)
            v.setViewVisibility(R.id.dashboard_apps_title,if(showApps) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.dashboard_apps, if (showApps && apps.isEmpty()) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.dashboard_app_list, if (showApps && apps.isNotEmpty()) View.VISIBLE else View.GONE)
            if (showApps && apps.isNotEmpty()) {
                val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(false).setViewTypeCount(1)
                val max = apps.maxOf { it.millis }.coerceAtLeast(1L)
                apps.take(12).forEachIndexed { index, app ->
                    items.addItem(index.toLong(), appRow(context, app, index + 1, max, theme, accent))
                }
                v.setRemoteAdapter(R.id.dashboard_app_list, items.build())
                val open = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("open_tab", 1)
                    data = android.net.Uri.parse("sotwidget://dashboard/$id/apps")
                }
                // Collection templates require mutable fill-ins; the target component,
                // tab and URI are fixed and the app re-queries the selected package.
                v.setPendingIntentTemplate(R.id.dashboard_app_list, PendingIntent.getActivity(context, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            }
            activity(R.id.dashboard_chart_total, 1)
            activity(R.id.dashboard_chart, 1)
            activity(R.id.dashboard_apps, 1)
            activity(R.id.dashboard_apps_title, 1)
        }
        return v
    }

    internal fun appRow(context: Context, app: AppSot, rank: Int, maxMillis: Long, theme: Int, accent: Int): RemoteViews {
        val colors = SotTheme.colors(theme)
        return RemoteViews(context.packageName, R.layout.widget_dashboard_app_row).apply {
            setTextViewText(R.id.dashboard_app_rank, rank.toString().padStart(2, '0'))
            setTextColor(R.id.dashboard_app_rank, colors.secondary)
            setTextViewText(R.id.dashboard_app_name, app.name)
            setTextColor(R.id.dashboard_app_name, colors.primary)
            setTextViewText(R.id.dashboard_app_duration, SotCalculator.formattedTime(app.millis))
            setTextColor(R.id.dashboard_app_duration, accent)
            setImageViewBitmap(R.id.dashboard_app_bar, bars(listOf(app.millis.toFloat() / maxMillis.coerceAtLeast(1L)), accent, colors.border, 192, 8))
            setOnClickFillInIntent(R.id.dashboard_app_row, Intent().putExtra("open_app_package", app.packageName))
            setContentDescription(R.id.dashboard_app_row, "${app.name}, ${SotCalculator.formattedTime(app.millis)}, recorded foreground time, open usage details")
        }
    }

    private fun labeledWeek(week: List<DailySot>, values: List<Float>, accent: Int, colors: SotTheme.Colors, height:Int=100): Bitmap {
        val b = Bitmap.createBitmap(480, height, Bitmap.Config.ARGB_8888)
        if (week.isEmpty()) return b
        val c = Canvas(b)
        c.drawBitmap(bars(values, accent, colors.border, 480, height-34), 0f, 0f, null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.secondary; textSize = 19f; textAlign = Paint.Align.CENTER }
        val gap = 9f
        val w = (480f - gap * (week.size - 1)) / week.size
        week.forEachIndexed { i, day ->
            val center = i * (w + gap) + w / 2
            c.drawText(day.label.take(3), center, height - 10f, p)
            if (day.millis == null) c.drawText("—", center, (height - 34f) / 2f + 7f, p)
        }
        return b
    }

    private fun bars(values: List<Float>, accent: Int, track: Int, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (values.isEmpty()) return bitmap
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = if (values.size == 1) 0f else 9f
        val w = (width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, raw ->
            val left = i * (w + gap)
            val radius = minOf(6f, w / 2f, height / 2f)
            paint.color = track
            canvas.drawRoundRect(left, 0f, left + w, height.toFloat(), radius, radius, paint)
            val fraction = raw.coerceIn(0f, 1f)
            if (fraction > 0f) {
                paint.color = accent
                if (values.size == 1) canvas.drawRoundRect(left, 0f, left + w * fraction, height.toFloat(), radius, radius, paint)
                else canvas.drawRoundRect(left, height * (1f - fraction), left + w, height.toFloat(), radius, radius, paint)
            }
        }
        return bitmap
    }
}
