package com.personal.sotwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent

abstract class BaseSotWidgetProvider : AppWidgetProvider() {
    protected abstract val layoutRes: Int
    protected abstract val widgetKind: SotWidgetRenderer.Kind

    override fun onEnabled(context: Context) { super.onEnabled(context); WidgetUpdater.schedule(context) }
    override fun onDisabled(context: Context) { super.onDisabled(context); WidgetUpdater.schedule(context) }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach {
            WidgetUpdater.revisions.forget(it)
            WidgetPreferences.clearWidget(context, it)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val owned = ids.filter { manager.getAppWidgetInfo(it)?.provider == ComponentName(context, javaClass) }.toIntArray()
        if (owned.isEmpty()) return
        WidgetUpdater.schedule(context)
        SotWidgetRenderer.update(context, manager, owned, layoutRes, widgetKind)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, options)
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(context, javaClass)) return
        SotWidgetRenderer.update(context, manager, intArrayOf(id), layoutRes, widgetKind)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.component != null && intent.component != ComponentName(context, javaClass)) return
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_CYCLE_MODE -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val manager = AppWidgetManager.getInstance(context)
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                    manager.getAppWidgetInfo(widgetId)?.provider == ComponentName(context, javaClass)) {
                    val next = (WidgetPreferences.trackingMode(context, widgetId) + 1) % 3
                    WidgetPreferences.setTrackingMode(context, widgetId, next)
                    SotWidgetRenderer.update(context, manager, intArrayOf(widgetId), layoutRes, widgetKind)
                }
            }
            ACTION_SET_MODE, ACTION_REFRESH -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val manager = AppWidgetManager.getInstance(context)
                val component = manager.getAppWidgetInfo(id)?.provider
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID && component != null && component.packageName == context.packageName &&
                    component.className == javaClass.name) {
                    if (intent.action == ACTION_SET_MODE) {
                        val mode = intent.getIntExtra(EXTRA_MODE, -1)
                        if (mode !in WidgetPreferences.SINCE_MIDNIGHT..WidgetPreferences.SINCE_FULL_CHARGE) return
                        WidgetPreferences.setTrackingMode(context, id, mode)
                    }
                    SotWidgetRenderer.update(context, manager, intArrayOf(id), layoutRes, widgetKind)
                }
            }
            Intent.ACTION_USER_PRESENT -> {
                val pending = goAsync()
                WidgetUpdater.refreshFromBroadcast(context, pending)
            }
        }
    }

    companion object {
        const val ACTION_SET_MODE = "com.personal.sotwidget.ACTION_SET_MODE"
        const val EXTRA_MODE = "tracking_mode"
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