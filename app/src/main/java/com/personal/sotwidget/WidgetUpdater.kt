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
        val component = ComponentName(context, SotWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isNotEmpty()) SotWidgetProvider.updateWidgets(context, manager, ids)
    }

    fun schedule(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, SotWidgetProvider::class.java)
        if (manager.getAppWidgetIds(component).isEmpty()) return
        val request = PeriodicWorkRequestBuilder<SotUpdateWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
