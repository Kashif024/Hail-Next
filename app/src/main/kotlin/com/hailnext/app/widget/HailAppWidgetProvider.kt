package com.hailnext.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import com.hailnext.app.R
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.api.ApiActivity
import com.hailnext.app.ui.main.MainActivity
import com.hailnext.app.utils.HTarget

/**
 * Resizable home screen widget displaying checked/tagged apps with one-tap unfreeze & launch
 * plus optional header batch actions.
 */
class HailAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetId ->
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach(HailData::removeWidgetConfig)
    }

    companion object {
        fun updateWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HailAppWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { updateAppWidget(context, manager, it) }
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_grid)
        }

        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val tagId = HailData.getWidgetTagId(appWidgetId)
            val showHeader = HailData.isWidgetShowHeader(appWidgetId)
            val opacity = HailData.getWidgetOpacity(appWidgetId)
            val tagPair = HailData.tags.find { it.second == tagId }
            val title = when (tagId) {
                HailData.WIDGET_TAG_ALL -> context.getString(R.string.app_name)
                HailData.WIDGET_TAG_PINNED -> context.getString(R.string.action_pin)
                else -> tagPair?.first ?: context.getString(R.string.app_name)
            }

            val views = RemoteViews(context.packageName, R.layout.appwidget_hail).apply {
                setInt(R.id.widget_bg, "setImageAlpha", (opacity * 255 / 100).coerceIn(60, 255))
                setViewVisibility(R.id.widget_header, if (showHeader) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_title, title)

                val mainPi = PendingIntent.getActivity(
                    context,
                    appWidgetId * 10 + 1,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_title, mainPi)

                val freezeIntent = (if (tagPair != null) {
                    HailApi.getIntentForTag(HailApi.ACTION_FREEZE_TAG, tagPair.first)
                } else {
                    Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED).setPackage(context.packageName)
                }).setClass(context, ApiActivity::class.java)
                setOnClickPendingIntent(
                    R.id.widget_btn_freeze,
                    PendingIntent.getActivity(
                        context,
                        appWidgetId * 10 + 2,
                        freezeIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                val unfreezeIntent = (if (tagPair != null) {
                    HailApi.getIntentForTag(HailApi.ACTION_UNFREEZE_TAG, tagPair.first)
                } else {
                    Intent(HailApi.ACTION_UNFREEZE_ALL).setPackage(context.packageName)
                }).setClass(context, ApiActivity::class.java)
                setOnClickPendingIntent(
                    R.id.widget_btn_unfreeze,
                    PendingIntent.getActivity(
                        context,
                        appWidgetId * 10 + 3,
                        unfreezeIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                val lockFreezeIntent = Intent(HailApi.ACTION_LOCK_FREEZE)
                    .setPackage(context.packageName)
                    .setClass(context, ApiActivity::class.java)
                setOnClickPendingIntent(
                    R.id.widget_btn_lock_freeze,
                    PendingIntent.getActivity(
                        context,
                        appWidgetId * 10 + 4,
                        lockFreezeIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                val serviceIntent = Intent(context, HailWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = toUri(Intent.URI_INTENT_SCHEME).toUri()
                }
                @Suppress("DEPRECATION")
                setRemoteAdapter(R.id.widget_grid, serviceIntent)
                setEmptyView(R.id.widget_grid, R.id.widget_empty)

                val templateIntent = Intent(HailApi.ACTION_LAUNCH)
                    .setPackage(context.packageName)
                    .setClass(context, ApiActivity::class.java)
                val templateFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (HTarget.S) PendingIntent.FLAG_MUTABLE else 0
                setPendingIntentTemplate(
                    R.id.widget_grid,
                    PendingIntent.getActivity(context, appWidgetId, templateIntent, templateFlags)
                )
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
