package com.personal.sotwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

abstract class BaseSotWidgetProvider : AppWidgetProvider() {
    protected abstract val layoutRes: Int
    protected abstract val widgetKind: SotWidgetRenderer.Kind

    override fun onEnabled(context: Context) { super.onEnabled(context); WidgetUpdater.schedule(context) }
    override fun onDisabled(context: Context) { super.onDisabled(context); WidgetUpdater.schedule(context) }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.schedule(context)
        SotWidgetRenderer.update(context, manager, ids, layoutRes, widgetKind)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, options)
        SotWidgetRenderer.update(context, manager, intArrayOf(id), layoutRes, widgetKind)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_CYCLE_MODE -> {
                WidgetPreferences.setTrackingMode(context, (WidgetPreferences.trackingMode(context) + 1) % 3)
                WidgetUpdater.refresh(context)
            }
            ACTION_REFRESH, Intent.ACTION_USER_PRESENT -> WidgetUpdater.refresh(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.personal.sotwidget.ACTION_REFRESH"
        const val ACTION_CYCLE_MODE = "com.personal.sotwidget.ACTION_CYCLE_MODE"
    }
}

class SotCompactWidgetProvider : BaseSotWidgetProvider() {
    override val layoutRes = R.layout.widget_sot_compact
    override val widgetKind = SotWidgetRenderer.Kind.COMPACT
}
class SotRingWidgetProvider : BaseSotWidgetProvider() {
    override val layoutRes = R.layout.widget_sot_ring
    override val widgetKind = SotWidgetRenderer.Kind.RING
}
class SotCardWidgetProvider : BaseSotWidgetProvider() {
    override val layoutRes = R.layout.widget_sot_card
    override val widgetKind = SotWidgetRenderer.Kind.CARD
}