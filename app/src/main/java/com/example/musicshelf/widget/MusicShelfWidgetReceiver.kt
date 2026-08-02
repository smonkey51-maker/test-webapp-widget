package com.example.musicshelf.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.example.musicshelf.work.CatalogSyncWorker

/**
 * Bridges the AppWidget broadcast world to the Glance widget.
 *
 * Note `updatePeriodMillis="0"` in the provider XML: the platform's own update alarm is
 * unreliable and capped at 30 minutes anyway, so refreshes are driven by WorkManager
 * instead. This receiver only starts that work when the first widget is placed.
 */
class MusicShelfWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = MusicShelfWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        CatalogSyncWorker.schedulePeriodic(context)
        CatalogSyncWorker.enqueueImmediate(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // Last widget removed: nothing left to keep fresh.
        CatalogSyncWorker.cancelAll(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // A widget restored from backup or re-added can be showing a stale catalog.
        CatalogSyncWorker.enqueueImmediate(context)
    }
}
