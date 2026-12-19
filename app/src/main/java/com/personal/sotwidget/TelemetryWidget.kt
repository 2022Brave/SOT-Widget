package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.BatteryManager
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.util.Locale

object TelemetryWidget {
    enum class Kind { BATTERY, CHARGING }
    private val providers = listOf(BatteryInsightsWidgetProvider::class.java to Kind.BATTERY,
        ChargingInsightsWidgetProvider::class.java to Kind.CHARGING)
    fun hasWidgets(context: Context, manager: AppWidgetManager) =
        providers.any { manager.getAppWidgetIds(ComponentName(context, it.first)).isNotEmpty() }

    fun refreshAll(context: Context, manager: AppWidgetManager, data: WidgetRefreshData = WidgetRefreshData(context)) {
        providers.forEach { (provider, kind) ->
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isNotEmpty()) update(context, manager, ids, kind, data)
        }
    }

    internal fun expanded(width: Int, height: Int) = width >= 225 && height >= 220
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, kind: Kind,
               data: WidgetRefreshData = WidgetRefreshData(context)) {
        if (ids.isEmpty()) return
        val battery = data.battery
        val history by lazy { BatteryHistory.samples(context, 1).filter { it.level in 0..100 } }
        val sessions by lazy { ChargeTracker.sessions(context).sortedByDescending { it.endedAt }.take(3) }
        ids.forEach { id ->
            try {
                val options = manager.getAppWidgetOptions(id)
                fun views(width: Int, height: Int): RemoteViews {
                    val large = expanded(width, height)
                    return render(context, id, kind, large, battery,
                        if (large && kind == Kind.BATTERY) history else emptyList(),
                        if (large && kind == Kind.CHARGING) sessions else emptyList(), width, height, data)
                }
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                val remote = if (!sizes.isNullOrEmpty()) {
                    val map = linkedMapOf<android.util.SizeF, RemoteViews>()
                    sizes.distinct().take(16).forEach { map[it] = views(it.width.toInt(), it.height.toInt()) }
                    RemoteViews(map)
                } else views(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
                manager.updateAppWidget(id, remote)
            } catch (error: Exception) {
                android.util.Log.e("TelemetryWidget", "Failed widget update for $id", error)
            }
        }
    }

    internal fun render(context: Context, id: Int, kind: Kind, large: Boolean, battery: BatterySnapshot,
                        history: List<BatteryHistorySample>, sessions: List<ChargeSession>, width: Int = 240, height: Int = 240,
                        data: WidgetRefreshData? = null): RemoteViews {
        val theme = WidgetPreferences.theme(context, id)
        val colors = SotTheme.colors(theme)
        val accent = SotTheme.readableAccent(theme, WidgetPreferences.accent(context, id))
        val views = RemoteViews(context.packageName, WidgetTypography.layout(
            if (large) R.layout.widget_telemetry_expanded else R.layout.widget_telemetry_small,WidgetPreferences.typography(context,id)))
        fun text(view: Int, value: String, color: Int = colors.primary) {
            views.setTextViewText(view, value)
            views.setTextColor(view, color)
        }
        fun number(value: Float, format: String) = String.format(Locale.US, format, value)
        val reading = ChargingReading.from(battery)
        val isCharging = reading.state == ChargingState.CHARGING
        val chargingStyle = WidgetPreferences.chargingStyle(context, id)
        val powerAvailable = reading.watts != null
        val level = if (battery.level in 0..100) "${battery.level}%" else "—"
        val charging = kind == Kind.CHARGING
        views.setImageViewResource(R.id.telemetry_background, SotTheme.widgetBackground(theme, WidgetPreferences.corner(context, id), WidgetPreferences.glassFinish(context, id)))
        views.setInt(R.id.telemetry_background, "setImageAlpha", WidgetPreferences.opacity(context, id) * 255 / 100)
        text(R.id.telemetry_title, if (charging) "CHARGING LIVE" else "BATTERY INSIGHTS", accent)
        text(R.id.telemetry_value, if (charging) {
            if (!isCharging) level else if (powerAvailable) number(reading.watts ?: 0f, "%.1f W") else level
        } else level)
        views.setTextViewTextSize(R.id.telemetry_value, android.util.TypedValue.COMPLEX_UNIT_SP,
            WidgetTypography.fit(WidgetSizing.timerSp(width - 24, context.resources.configuration.fontScale, if (large) 40f else 32f, 7),
                WidgetPreferences.typography(context,id)))
        text(R.id.telemetry_status, when {
            isCharging -> "Charging · ${battery.source}"
            battery.status == BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
            battery.plugged != 0 -> "Plugged in · idle"
            else -> "On battery"
        }, colors.secondary)
        text(R.id.telemetry_secondary, if (charging) {
            when {
                reading.state == ChargingState.FULL -> "Charging complete"
                reading.state == ChargingState.CONNECTED -> "Connected · not charging"
                !isCharging -> "Connect power to track charging"
                !powerAvailable -> "$level · Power not reported"
                else -> "$level · Battery-side power"
            }
        } else
            if (battery.hasTemperature) number(battery.temperatureC, "%.1f°C") + " · " + BatteryMonitor.healthLabel(battery.health) else BatteryMonitor.healthLabel(battery.health), accent)
        views.setImageViewBitmap(R.id.telemetry_gauge, gauge(battery.level, accent, colors.border))
        views.setContentDescription(R.id.telemetry_gauge, if (battery.level in 0..100) "Battery level ${battery.level} percent" else "Battery level unavailable")
        if (large) {
            text(R.id.telemetry_details, if (charging)
                "Session peak  " + if (ChargeTracker.isChargingSessionActive(context) && ChargeTracker.currentSessionPeak(context) > 0f)
                    number(ChargeTracker.currentSessionPeak(context), "%.1f W") else "—"
                else "Voltage  " + if (battery.hasVoltage) number(battery.voltageV, "%.2f V") else "Not reported", colors.secondary)
            text(R.id.telemetry_history_title, if (charging) "RECENT CHARGES" else "BATTERY · LAST 24 HOURS", colors.secondary)
            val samples = history.filter { it.level in 0..100 }
            val connected = samples.zipWithNext().any { (a, b) -> b.timestamp - a.timestamp in 1L..3_600_000L }
            // At spacious sizes only, render one static style image. No launcher animation loop.
            val styleArt = charging && shouldShowArtwork(width, height, context.resources.configuration.fontScale,
                WidgetPreferences.showChargingArtwork(context, id))
            views.setViewVisibility(R.id.telemetry_chart, if ((!charging && connected) || styleArt) View.VISIBLE else View.GONE)
            if (styleArt) {
                val art = data?.chargingArtwork(chargingStyle, theme, accent)
                    ?: Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888).also {
                        ChargeArtwork(colors, accent).draw(Canvas(it), 220f, 220f, chargingStyle, reading, 0f, 0f)
                    }
                views.setImageViewBitmap(R.id.telemetry_chart, art)
                views.setContentDescription(R.id.telemetry_chart, chargingStyle.label + " · Open charging visualization")
            } else if (!charging && connected) {
                views.setImageViewBitmap(R.id.telemetry_chart, trend(samples, accent, colors.border))
                views.setContentDescription(R.id.telemetry_chart, "Recorded battery level over the last 24 hours")
            }
            val details = if (charging) {
                if (sessions.isEmpty()) "No completed sessions recorded" else sessions.joinToString("\n") {
                    val start = if (it.startLevel in 0..100) "${it.startLevel}%" else "—"
                    val end = if (it.endLevel in 0..100) "${it.endLevel}%" else "—"
                    "$start → $end  ·  " + SotCalculator.formattedTime(it.durationMs) +
                        if (it.peakWatts > 0f) "  ·  " + number(it.peakWatts, "%.1f W") else ""
                }
            } else if (!connected) "Not enough recorded samples" else
                "Recorded range  ${samples.minOf { it.level }}–${samples.maxOf { it.level }}%"
            text(R.id.telemetry_history, details, colors.primary)
        }
        val provider = if (charging) ChargingInsightsWidgetProvider::class.java else BatteryInsightsWidgetProvider::class.java
        val refresh = Intent(context, provider).setAction(BaseSotWidgetProvider.ACTION_REFRESH)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        views.setOnClickPendingIntent(R.id.telemetry_refresh, PendingIntent.getBroadcast(context, id, refresh,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        views.setTextColor(R.id.telemetry_refresh, accent)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", if (charging) 2 else 3)
            this.data = android.net.Uri.parse("sotwidget://telemetry/$id")
        }
        val openPending = PendingIntent.getActivity(context, id, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(R.id.telemetry_root, openPending)
        if (large) {
            val artPending = if (charging) PendingIntent.getActivity(context, id,
                Intent(open).apply {
                    this.data = android.net.Uri.parse("sotwidget://charging-showcase/$id")
                    putExtra("charging_showcase_style", chargingStyle.name)
                }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) else openPending
            views.setOnClickPendingIntent(R.id.telemetry_chart, artPending)
        }
        return views
    }

    internal fun shouldShowArtwork(width: Int, height: Int, fontScale: Float, enabled: Boolean): Boolean =
        enabled && width >= 240 && height >= 340 * fontScale.coerceAtLeast(1f)
    private fun gauge(level: Int, accent: Int, track: Int): Bitmap {
        val b = Bitmap.createBitmap(320, 20, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = track }
        c.drawRoundRect(0f, 0f, 320f, 20f, 10f, 10f, p)
        if (level in 1..100) {
            p.color = accent
            c.drawRoundRect(0f, 0f, level * 3.2f, 20f, 10f, 10f, p)
        }
        return b
    }

    private fun trend(samples: List<BatteryHistorySample>, accent: Int, track: Int): Bitmap {
        val b = Bitmap.createBitmap(420, 100, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = track; strokeWidth = 1f }
        for (y in listOf(4f, 50f, 96f)) c.drawLine(3f, y, 417f, y, p)
        val end = System.currentTimeMillis()
        val start = end - 86_400_000L
        p.color = accent; p.strokeWidth = 3f; p.strokeCap = Paint.Cap.ROUND
        samples.zipWithNext().forEach { (a, z) ->
            // Avoid pretending to know what occurred across long sampling gaps.
            if (z.timestamp - a.timestamp <= 60L * 60L * 1000L) {
                fun x(t: Long) = 3f + ((t - start).toDouble() / 86_400_000).coerceIn(0.0, 1.0).toFloat() * 414f
                fun y(level: Int) = 96f - level * .92f
                c.drawLine(x(a.timestamp), y(a.level), x(z.timestamp), y(z.level), p)
            }
        }
        return b
    }
}

abstract class BaseTelemetryWidgetProvider : AppWidgetProvider() {
    protected abstract val kind: TelemetryWidget.Kind
    override fun onEnabled(context: Context) { WidgetUpdater.schedule(context) }
    override fun onDisabled(context: Context) { WidgetUpdater.schedule(context) }
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPreferences.clearWidget(context, it) }
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val owned = ids.filter { manager.getAppWidgetInfo(it)?.provider == ComponentName(context, javaClass) }.toIntArray()
        if (owned.isEmpty()) return
        WidgetUpdater.schedule(context)
        TelemetryWidget.update(context, manager, owned, kind)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(context, javaClass)) return
        TelemetryWidget.update(context, manager, intArrayOf(id), kind)
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.component != null && intent.component != ComponentName(context, javaClass)) return
        super.onReceive(context, intent)
        if (intent.action == BaseSotWidgetProvider.ACTION_REFRESH) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            val manager = AppWidgetManager.getInstance(context)
            if (manager.getAppWidgetInfo(id)?.provider == ComponentName(context, javaClass)) {
                TelemetryWidget.update(context, manager, intArrayOf(id), kind)
            }
        }
    }
}
class BatteryInsightsWidgetProvider : BaseTelemetryWidgetProvider() {
    override val kind = TelemetryWidget.Kind.BATTERY
}
class ChargingInsightsWidgetProvider : BaseTelemetryWidgetProvider() {
    override val kind = TelemetryWidget.Kind.CHARGING
}
