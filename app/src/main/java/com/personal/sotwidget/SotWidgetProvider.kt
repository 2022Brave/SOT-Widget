package com.personal.sotwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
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

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            WidgetUpdater.refresh(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.personal.sotwidget.ACTION_REFRESH"

        fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray
        ) {
            val hasAccess = SotCalculator.hasUsageAccess(context)
            val sotMillis = if (hasAccess) SotCalculator.todayMillis(context) else 0L
            val minutes = (sotMillis / 60_000L).toInt()
            val theme = WidgetPreferences.theme(context)
            val palette = palette(theme)

            widgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_sot).apply {
                    setInt(R.id.widget_root, "setBackgroundResource", palette.background)
                    setTextColor(R.id.time_value, palette.text)
                    setTextColor(R.id.screen_on_label, palette.accent)
                    setTextColor(R.id.widget_subtitle, palette.subtitle)
                    setTextViewText(R.id.time_value, SotCalculator.formattedTime(sotMillis))
                    setTextViewText(
                        R.id.widget_subtitle,
                        if (hasAccess) "Auto-updates • Tap to refresh" else "Open app to grant access"
                    )
                    setProgressBar(R.id.sot_progress, 360, minutes.coerceIn(0, 360), false)
                    setProgressTintList(R.id.sot_progress, ColorStateList.valueOf(palette.accent))
                    setProgressBackgroundTintList(
                        R.id.sot_progress,
                        ColorStateList.valueOf(palette.track)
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
            val subtitle: Int,
            val track: Int
        )

        private fun palette(theme: Int): Palette = when (theme) {
            WidgetPreferences.LIGHT -> Palette(
                R.drawable.bg_widget_light,
                Color.rgb(2, 132, 199),
                Color.rgb(15, 23, 42),
                Color.rgb(71, 85, 105),
                Color.rgb(226, 232, 240)
            )
            WidgetPreferences.LIQUID_GLASS -> Palette(
                R.drawable.bg_widget_liquid_glass,
                Color.rgb(48, 213, 200),
                Color.WHITE,
                Color.rgb(225, 245, 245),
                Color.argb(75, 255, 255, 255)
            )
            else -> Palette(
                R.drawable.bg_widget_amoled,
                Color.rgb(0, 217, 245),
                Color.WHITE,
                Color.rgb(170, 180, 190),
                Color.rgb(45, 45, 45)
            )
        }
    }
}
