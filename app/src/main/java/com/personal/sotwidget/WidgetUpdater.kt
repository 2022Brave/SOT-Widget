package com.personal.sotwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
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
        // Battery intelligence is an app feature, not conditional on launcher placement.
        // WorkManager is best-effort in Doze; never poll or animate widgets continuously.
        val request = PeriodicWorkRequestBuilder<SotUpdateWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    // Sticky battery state can lag the power broadcast. Coalesce a single delayed
    // reconciliation, subject to Android's normal background scheduling rules.
    fun reconcilePowerEvent(context: Context) {
        val request = OneTimeWorkRequestBuilder<SotUpdateWorker>()
            .setInitialDelay(10, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "sot-widget-power-reconcile", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) = schedule(context)
}