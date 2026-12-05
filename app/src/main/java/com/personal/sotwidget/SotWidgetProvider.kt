package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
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
        if (intent.action == ACTION_REFRESH || intent.action == Intent.ACTION_USER_PRESENT) {
            WidgetUpdater.refresh(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.personal.sotwidget.ACTION_REFRESH"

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
                    setTextColor(R.id.time_value, palette.text)
                    setTextColor(R.id.screen_on_label, palette.accent)
                    setTextColor(R.id.widget_subtitle, palette.subtitle)
                    if (hasAccess && !(mode == WidgetPreferences.SINCE_FULL_CHARGE &&
                            WidgetPreferences.lastFullCharge(context) == 0L)) {
                        val chronometerBase = SystemClock.elapsedRealtime() - sotMillis
                        setChronometer(R.id.time_value, chronometerBase, "%s", true)
                    } else {
                        setTextViewText(
                            R.id.time_value,
                            if (!hasAccess) "Access needed" else "—"
                        )
                    }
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
                    setProgressBar(
                        R.id.sot_progress,
                        360,
                        (sotMillis / 60_000L).toInt().coerceIn(0, 360),
                        false
                    )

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
                }
                manager.updateAppWidget(widgetId, views)
            }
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
