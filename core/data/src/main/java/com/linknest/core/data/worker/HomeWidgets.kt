package com.linknest.core.data.worker

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent

/** Redraws every placed widget. Call it when the library may have changed while no screen will be left. */
fun refreshHomeWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return // Null on devices without widgets.
    manager.getInstalledProvidersForPackage(context.packageName, null).forEach { info ->
        val widgetIds = manager.getAppWidgetIds(info.provider)
        if (widgetIds.isNotEmpty()) {
            context.sendBroadcast(
                Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setComponent(info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIds),
            )
        }
    }
}
