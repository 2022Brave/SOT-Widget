package com.personal.sotwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WidgetUpdater {
    private const val UNIQUE_WORK_NAME = "sot-widget-periodic-refresh"

    fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val data = WidgetRefreshData(context)
        update(context, manager, SotCompactWidgetProvider::class.java, R.layout.widget_sot_compact, SotWidgetRenderer.Kind.COMPACT, data)
        update(context, manager, SotRingWidgetProvider::class.java, R.layout.widget_sot_ring, SotWidgetRenderer.Kind.RING, data)
        update(context, manager, SotCardWidgetProvider::class.java, R.layout.widget_sot_card, SotWidgetRenderer.Kind.CARD, data)
        TelemetryWidget.refreshAll(context, manager, data)
    }

    private fun update(context: Context, manager: AppWidgetManager, provider: Class<out android.content.BroadcastReceiver>, layout: Int, kind: SotWidgetRenderer.Kind, data: WidgetRefreshData) {
        val ids = manager.getAppWidgetIds(ComponentName(context, provider))
        if (ids.isNotEmpty()) SotWidgetRenderer.update(context, manager, ids, layout, kind, data)
    }

    fun schedule(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val exists = manager.getAppWidgetIds(ComponentName(context, SotCompactWidgetProvider::class.java)).isNotEmpty() ||
            manager.getAppWidgetIds(ComponentName(context, SotRingWidgetProvider::class.java)).isNotEmpty() ||
            manager.getAppWidgetIds(ComponentName(context, SotCardWidgetProvider::class.java)).isNotEmpty() ||
            TelemetryWidget.hasWidgets(context, manager)
        if (!exists) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<SotUpdateWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) = schedule(context)
}