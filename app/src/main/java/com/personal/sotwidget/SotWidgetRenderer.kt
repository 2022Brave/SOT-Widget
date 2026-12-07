package com.personal.sotwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews

object SotWidgetRenderer {
    enum class Kind { COMPACT, RING, CARD }

    // Temporary diagnostic renderer: deliberately avoids UsageStats, BatteryManager,
    // WorkManager, Chronometer, custom drawables, PendingIntents and bitmap actions.
    // If this minimal RemoteViews tree still fails, the issue is outside the rich renderer.
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, layout: Int, kind: Kind) {
        if (ids.isEmpty()) return
        val views = RemoteViews(context.packageName, R.layout.widget_sot_smoke)
        views.setTextViewText(R.id.widget_smoke_text, "SOT WIDGET HOST TEST")
        manager.updateAppWidget(ids, views)
    }
}
