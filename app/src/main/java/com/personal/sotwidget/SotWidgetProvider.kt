package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.widget.RemoteViews

class SotWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdater.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdater.cancel(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetUpdater.schedule(context)
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_CYCLE_MODE) {
            WidgetPreferences.setTrackingMode(context, (WidgetPreferences.trackingMode(context) + 1) % 3)
            WidgetUpdater.refresh(context)
        } else if (intent.action == ACTION_REFRESH || intent.action == Intent.ACTION_USER_PRESENT) {
            WidgetUpdater.refresh(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.personal.sotwidget.ACTION_REFRESH"
        const val ACTION_CYCLE_MODE = "com.personal.sotwidget.ACTION_CYCLE_MODE"

        fun updateWidgets(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
            ChargeTracker.recordIfFullAndPlugged(context)
            val hasAccess = SotCalculator.hasUsageAccess(context)
            val mode = WidgetPreferences.trackingMode(context)
            val sotMillis = if (hasAccess) SotCalculator.currentMillis(context, mode) else 0L
            val theme = WidgetPreferences.theme(context)
            val palette = palette(theme, WidgetPreferences.accent(context), WidgetPreferences.corner(context))

            widgetIds.forEach { widgetId ->
                val options = manager.getAppWidgetOptions(widgetId)
                val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                val layout = when {
                    minWidth >= 250 && minHeight >= 150 -> R.layout.widget_sot_dashboard
                    minWidth >= 250 -> R.layout.widget_sot_wide
                    else -> R.layout.widget_sot
                }
                val views = RemoteViews(context.packageName, layout).apply {
                    setInt(R.id.widget_root, "setBackgroundResource", palette.background)
                    setTextColor(R.id.widget_title, palette.text)
                    setTextColor(R.id.time_value, palette.text)
                    setTextColor(R.id.time_placeholder, palette.text)
                    setTextColor(R.id.screen_on_label, palette.accent)
                    setTextColor(R.id.widget_subtitle, palette.subtitle)
                    setTextColor(R.id.today_metric, palette.subtitle)
                    setTextColor(R.id.period_metric, palette.subtitle)
                    setTextColor(R.id.widget_cycle, palette.text)
                    setTextColor(R.id.widget_refresh, palette.text)
                    setTextColor(R.id.widget_status, Color.rgb(34, 197, 94))
                    val missingChargeAnchor = mode == WidgetPreferences.SINCE_FULL_CHARGE && WidgetPreferences.lastFullCharge(context) == 0L
                    if (hasAccess && !missingChargeAnchor) {
                        setViewVisibility(R.id.time_value, android.view.View.VISIBLE)
                        setViewVisibility(R.id.time_placeholder, android.view.View.GONE)
                        setChronometer(R.id.time_value, SystemClock.elapsedRealtime() - sotMillis, "%s", true)
                    } else {
                        setChronometer(R.id.time_value, SystemClock.elapsedRealtime(), "%s", false)
                        setViewVisibility(R.id.time_value, android.view.View.GONE)
                        setViewVisibility(R.id.time_placeholder, android.view.View.VISIBLE)
                        setTextViewText(R.id.time_placeholder, if (!hasAccess) "Access needed" else "—")
                    }
                    val today = if (hasAccess) SotCalculator.todayMillis(context) else 0L
                    setTextViewText(R.id.today_metric, "Today  " + SotCalculator.formattedTime(today))
                    val sinceMode = if (mode == WidgetPreferences.SINCE_RESTART) WidgetPreferences.SINCE_RESTART else WidgetPreferences.SINCE_FULL_CHARGE
                    val sinceLabel = if (mode == WidgetPreferences.SINCE_RESTART) "Since boot" else "Since charge"
                    setTextViewText(R.id.period_metric, sinceLabel + "  " + SotCalculator.formattedTime(if (hasAccess) SotCalculator.currentMillis(context, sinceMode) else 0L))
                    setImageViewBitmap(R.id.widget_ring, makeRingBitmap(palette.accent, (SotCalculator.todayMillis(context) / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f)))
                    setTextViewText(R.id.widget_status, "●  Active")
                    setTextViewText(R.id.screen_on_label, SotCalculator.modeLabel(mode))
                    setTextViewText(
                        R.id.widget_subtitle,
                        when {
                            !hasAccess -> "Open app to grant Usage Access"
                            mode == WidgetPreferences.SINCE_FULL_CHARGE &&
                                WidgetPreferences.lastFullCharge(context) == 0L -> "Connect at 100% to start tracking"
                            else -> "Live while screen is on • Tap to refresh"
                        }
                    )
                    setProgressBar(R.id.sot_progress, 480, (SotCalculator.todayMillis(context) / 60_000L).toInt().coerceIn(0, 480), false)
                    setColorStateList(R.id.sot_progress, "setProgressTintList", android.content.res.ColorStateList.valueOf(palette.accent))
                    val pillBackground = when (theme) {
                        WidgetPreferences.LIGHT -> R.drawable.bg_widget_pill_light
                        WidgetPreferences.LIQUID_GLASS -> R.drawable.bg_widget_pill_glass
                        else -> R.drawable.bg_widget_pill_amoled
                    }
                    setInt(R.id.widget_cycle, "setBackgroundResource", pillBackground)
                    setInt(R.id.widget_refresh, "setBackgroundResource", pillBackground)
                    if (theme == WidgetPreferences.LIGHT) {
                        setTextColor(R.id.widget_cycle, Color.rgb(15, 23, 42))
                        setTextColor(R.id.widget_refresh, Color.rgb(15, 23, 42))
                    }
                    val cycleIntent = Intent(context, SotWidgetProvider::class.java).apply { action = ACTION_CYCLE_MODE }
                    val cyclePending = PendingIntent.getBroadcast(context, widgetId + 10000, cycleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    setOnClickPendingIntent(R.id.widget_cycle, cyclePending)

                    val refreshIntent = Intent(context, SotWidgetProvider::class.java).apply {
                        action = ACTION_REFRESH
                        component = ComponentName(context, SotWidgetProvider::class.java)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        widgetId,
                        refreshIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                    setOnClickPendingIntent(R.id.widget_refresh, pendingIntent)
                }
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun makeRingBitmap(accent: Int, progress: Float): Bitmap {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val stroke = 13f
            val bounds = RectF(stroke, stroke, size - stroke, size - stroke)
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; color = 0x33FFFFFF }
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; color = accent }
            canvas.drawArc(bounds, 0f, 360f, false, track)
            canvas.drawArc(bounds, -90f, 360f * progress, false, arc)
            return bitmap
        }

        private data class Palette(
            val background: Int,
            val accent: Int,
            val text: Int,
            val subtitle: Int
        )

        private fun palette(theme: Int, accentChoice: Int, corner: Int): Palette {
            val accent = when (accentChoice) {
                WidgetPreferences.ACCENT_EMERALD -> Color.rgb(52, 211, 153)
                WidgetPreferences.ACCENT_VIOLET -> Color.rgb(167, 139, 250)
                WidgetPreferences.ACCENT_AMBER -> Color.rgb(251, 191, 36)
                else -> Color.rgb(0, 217, 245)
            }
            val background = when (theme) {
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
            return when (theme) {
                WidgetPreferences.LIGHT -> Palette(
                    background, accent, Color.rgb(15, 23, 42), Color.rgb(71, 85, 105)
                )
                WidgetPreferences.LIQUID_GLASS -> Palette(
                    background, accent, Color.WHITE, Color.rgb(225, 245, 245)
                )
                else -> Palette(
                    background, accent, Color.WHITE, Color.rgb(170, 180, 190)
                )
            }
        }
    }
}
