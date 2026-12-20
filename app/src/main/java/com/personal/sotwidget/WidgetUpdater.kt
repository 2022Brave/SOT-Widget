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
import java.util.concurrent.Executors
import android.util.Log
import android.content.BroadcastReceiver
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

object WidgetUpdater {
    private const val UNIQUE_WORK_NAME = "sot-widget-periodic-refresh"

    internal val revisions = WidgetRenderRevisions()
    private val batchLock = Any()
    private val queue = WidgetRefreshQueue<Context>(
        Executors.newSingleThreadExecutor { task -> Thread(task, "SOT-widget-refresh").apply { isDaemon = true } },
        { refreshBlocking(it) },
        { Log.e("WidgetUpdater", "Widget refresh failed", it) }
    )

    fun requestRefresh(context: Context, complete: (() -> Unit)? = null) =
        queue.request(context.applicationContext, complete)

    // Keep receiver work bounded even if a slow launcher delays a queued render.
    // The normal WorkManager schedule remains the eventual fallback.
    internal fun refreshFromBroadcast(context: Context, pending: BroadcastReceiver.PendingResult?) {
        if (pending == null) { requestRefresh(context); return }
        val handler = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val finish = Runnable { if (finished.compareAndSet(false, true)) pending.finish() }
        handler.postDelayed(finish, 8_000L)
        requestRefresh(context) {
            handler.removeCallbacks(finish)
            finish.run()
        }
    }

    /** WorkManager already runs off the UI thread; wait for a complete batch before reporting success. */
    internal fun refreshBlocking(context: Context, observeEvenWithoutWidgets: Boolean = false): Unit = synchronized(batchLock) {
        val manager = AppWidgetManager.getInstance(context)
        fun ids(provider: Class<*>) = manager.getAppWidgetIds(ComponentName(context, provider))
        val compact = ids(SotCompactWidgetProvider::class.java)
        val ring = ids(SotRingWidgetProvider::class.java)
        val card = ids(SotCardWidgetProvider::class.java)
        val battery = ids(BatteryInsightsWidgetProvider::class.java)
        val charging = ids(ChargingInsightsWidgetProvider::class.java)
        val all = compact + ring + card + battery + charging
        if (all.isEmpty() && !observeEvenWithoutWidgets) return@synchronized
        val tokens = revisions.begin(all)
        val modes = (compact + ring + card).map { WidgetPreferences.trackingMode(context, it) }.toSet()
        val data = WidgetRefreshData(context, modes)
        // Observation continues even with no installed widgets.
        if (observeEvenWithoutWidgets) data.battery
        if (compact.isNotEmpty()) SotWidgetRenderer.update(context, manager, compact, R.layout.widget_sot_compact, SotWidgetRenderer.Kind.COMPACT, data, tokens)
        if (ring.isNotEmpty()) SotWidgetRenderer.update(context, manager, ring, R.layout.widget_sot_ring, SotWidgetRenderer.Kind.RING, data, tokens)
        if (card.isNotEmpty()) SotWidgetRenderer.update(context, manager, card, R.layout.widget_sot_card, SotWidgetRenderer.Kind.CARD, data, tokens)
        if (battery.isNotEmpty()) TelemetryWidget.update(context, manager, battery, TelemetryWidget.Kind.BATTERY, data, tokens)
        if (charging.isNotEmpty()) TelemetryWidget.update(context, manager, charging, TelemetryWidget.Kind.CHARGING, data, tokens)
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