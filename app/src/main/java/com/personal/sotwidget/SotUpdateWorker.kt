package com.personal.sotwidget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class SotUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ChargeTracker.recordIfFullAndPlugged(applicationContext)
        WidgetUpdater.refresh(applicationContext)
        return Result.success()
    }
}
