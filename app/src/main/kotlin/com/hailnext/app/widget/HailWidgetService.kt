package com.hailnext.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.hailnext.app.HailApp
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.NameComparator

class HailWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        HailWidgetFactory(applicationContext, intent)

    private class HailWidgetFactory(
        private val context: Context,
        intent: Intent
    ) : RemoteViewsFactory {
        private val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )

        @Volatile
        private var items: List<AppInfo> = emptyList()

        private val grayscaleColorFilter by lazy {
            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }

        private val iconSizePx by lazy {
            (context.resources.displayMetrics.density * 44f).toInt().coerceIn(48, 96)
        }

        override fun onCreate() {
            onDataSetChanged()
        }

        override fun onDataSetChanged() {
            val tagId = HailData.getWidgetTagId(appWidgetId)
            items = HailData.checkedList.filter { info ->
                info.applicationInfo != null && when (tagId) {
                    HailData.WIDGET_TAG_ALL -> true
                    HailData.WIDGET_TAG_PINNED -> info.pinned
                    else -> tagId in info.tagIdList
                }
            }.sortedWith(NameComparator)
        }

        override fun onDestroy() {
            items = emptyList()
            if (!HailApp.hasVisibleActivity) {
                AppIconCache.clear()
            }
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val snapshot = items
            if (position !in snapshot.indices) return loadingView
            val info = snapshot[position]
            val appInfo = info.applicationInfo
            val activeAction = AppManager.activeFreezeAction(info.packageName)
            val frozen = activeAction != null

            return RemoteViews(context.packageName, R.layout.item_widget).apply {
                if (appInfo != null) {
                    val raw = AppIconCache.getOrLoadBitmap(context, appInfo, HPackages.myUserId, iconSizePx)
                    val sized = ensureCompactBitmap(raw, iconSizePx)
                    val displayBitmap = if (frozen) {
                        renderFrozenBitmap(sized, grayscale = HailData.grayscaleIcon, alphaFraction = HailData.frozenIconAlpha)
                    } else {
                        sized
                    }
                    setImageViewBitmap(R.id.widget_app_icon, displayBitmap)
                } else {
                    setImageViewResource(R.id.widget_app_icon, R.drawable.ic_round_frozen)
                }

                setViewVisibility(R.id.widget_badge_frozen, if (frozen) View.VISIBLE else View.GONE)
                if (frozen) {
                    setInt(
                        R.id.widget_badge_frozen,
                        "setColorFilter",
                        ContextCompat.getColor(context, AppManager.freezeBadgeColorRes(activeAction))
                    )
                }
                setViewVisibility(R.id.widget_badge_whitelist, if (info.whitelisted) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_badge_keep_frozen, if (info.effectiveKeepFrozen) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_app_name, info.name)
                setTextColor(
                    R.id.widget_app_name,
                    ContextCompat.getColor(
                        context,
                        if (HailData.grayscaleIcon && frozen) R.color.md_theme_onSurfaceVariant
                        else R.color.md_theme_onSurface
                    )
                )

                val fillInIntent = Intent().putExtra(HailData.KEY_PACKAGE, info.packageName)
                setOnClickFillInIntent(R.id.widget_item_root, fillInIntent)
            }
        }

        private fun ensureCompactBitmap(source: Bitmap, maxSize: Int): Bitmap {
            if (source.width <= maxSize && source.height <= maxSize) return source
            return source.scale(maxSize, maxSize)
        }

        private fun renderFrozenBitmap(source: Bitmap, grayscale: Boolean, alphaFraction: Float): Bitmap =
            createBitmap(source.width, source.height).also { out ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    if (grayscale) colorFilter = grayscaleColorFilter
                    alpha = (alphaFraction * 255f).toInt().coerceIn(0, 255)
                }
                Canvas(out).drawBitmap(source, 0f, 0f, paint)
            }

        override fun getLoadingView(): RemoteViews =
            RemoteViews(context.packageName, R.layout.item_widget)

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long =
            items.getOrNull(position)?.packageName?.hashCode()?.toLong() ?: position.toLong()

        override fun hasStableIds(): Boolean = true
    }
}
