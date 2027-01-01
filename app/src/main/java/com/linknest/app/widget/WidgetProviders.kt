package com.linknest.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import com.linknest.app.R
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val COLLECTION_LINK_LIMIT = 4

/** Loads the widget's data once, then renders it for every widget id at that widget's own height. */
abstract class BaseWidgetProvider(private val defaultMinHeightDp: Int) : AppWidgetProvider() {
    protected abstract suspend fun views(
        context: Context,
        entryPoint: WidgetEntryPoint,
    ): (minHeightDp: Int) -> RemoteViews

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
                val build = views(context, entryPoint)
                appWidgetIds.forEach { widgetId ->
                    val minHeightDp = appWidgetManager.getAppWidgetOptions(widgetId)
                        .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defaultMinHeightDp)
                    appWidgetManager.updateAppWidget(widgetId, build(minHeightDp))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e("LinkNestWidget", "Widget update failed", failure)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }
}

// Placed widgets are bound to these class names and this package: never rename or move them.

class LinkNestWidgetProvider : BaseWidgetProvider(defaultMinHeightDp = 120) {
    override suspend fun views(context: Context, entryPoint: WidgetEntryPoint): (Int) -> RemoteViews {
        val links = entryPoint.getWidgetLinksUseCase()(COLLECTION_LINK_LIMIT)
        return { minHeightDp ->
            WidgetRemoteViewsFactory.buildCollectionWidget(
                context = context,
                minHeightDp = minHeightDp,
                title = context.getString(R.string.widget_pinned_title),
                subtitle = context.getString(R.string.widget_pinned_subtitle),
                emptyText = context.getString(R.string.widget_pinned_empty),
                links = links,
                titleDeepLink = "linknest://search?collection=pinned",
            )
        }
    }
}

class RecentLinksWidgetProvider : BaseWidgetProvider(defaultMinHeightDp = 120) {
    override suspend fun views(context: Context, entryPoint: WidgetEntryPoint): (Int) -> RemoteViews {
        val links = entryPoint.getRecentWidgetLinksUseCase()(COLLECTION_LINK_LIMIT)
        return { minHeightDp ->
            WidgetRemoteViewsFactory.buildCollectionWidget(
                context = context,
                minHeightDp = minHeightDp,
                title = context.getString(R.string.widget_recent_title),
                subtitle = context.getString(R.string.widget_recent_subtitle),
                emptyText = context.getString(R.string.widget_recent_empty),
                links = links,
                titleDeepLink = "linknest://search?collection=recent",
            )
        }
    }
}

class CategoryLinksWidgetProvider : BaseWidgetProvider(defaultMinHeightDp = 120) {
    override suspend fun views(context: Context, entryPoint: WidgetEntryPoint): (Int) -> RemoteViews {
        val snapshot = entryPoint.getCategoryWidgetSnapshotUseCase()(limit = COLLECTION_LINK_LIMIT)
        return { minHeightDp ->
            WidgetRemoteViewsFactory.buildCollectionWidget(
                context = context,
                minHeightDp = minHeightDp,
                title = snapshot.categoryName.ifBlank { context.getString(R.string.widget_category_title) },
                subtitle = context.getString(R.string.widget_category_subtitle),
                emptyText = context.getString(R.string.widget_category_empty),
                links = snapshot.links,
                titleDeepLink = snapshot.categoryId?.let { "linknest://category/$it" } ?: "linknest://dashboard",
            )
        }
    }
}

class QuickAddWidgetProvider : BaseWidgetProvider(defaultMinHeightDp = 72) {
    override suspend fun views(context: Context, entryPoint: WidgetEntryPoint): (Int) -> RemoteViews =
        { minHeightDp ->
            WidgetRemoteViewsFactory.buildQuickAddWidget(
                context = context,
                minHeightDp = minHeightDp,
                title = context.getString(R.string.widget_quick_add_title),
                body = context.getString(R.string.widget_quick_add_body),
            )
        }
}
