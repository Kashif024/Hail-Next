package com.hailnext.app.utils

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.ImageView
import androidx.collection.LruCache
import androidx.core.graphics.createBitmap
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HomeFolder
import com.hailnext.app.app.HomeShortcut
import kotlinx.coroutines.*
import me.zhanghai.android.appiconloader.AppIconLoader
import kotlin.coroutines.CoroutineContext

/**
 * @author Rikka
 * Source
 * https://raw.githubusercontent.com/RikkaApps/Shizuku/master/manager/src/main/java/moe/shizuku/manager/utils/AppIconCache.kt
 */
object AppIconCache : CoroutineScope {

    private class AppIconLruCache constructor(maxSize: Int) :
        LruCache<Triple<String, Int, Int>, Bitmap>(maxSize) {

        override fun sizeOf(key: Triple<String, Int, Int>, value: Bitmap): Int {
            return value.byteCount / 1024
        }
    }

    override val coroutineContext: CoroutineContext get() = Dispatchers.Main

    private val lruCache: LruCache<Triple<String, Int, Int>, Bitmap>

    private val dispatcher: CoroutineDispatcher

    private var appIconLoaders = mutableMapOf<Int, AppIconLoader>()

    private var shrinkNonAdaptiveIcons: Boolean

    private val cf by lazy { ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }

    init {
        // Bound icon bitmap cache (~1/8 heap, max 32 MB) and evict on background/trim signals.
        val maxMemory = Runtime.getRuntime().maxMemory() / 1024
        val availableCacheSize = (maxMemory / 8).toInt().coerceIn(4 * 1024, 32 * 1024)
        lruCache = AppIconLruCache(availableCacheSize)

        // Reuse Kotlin IO pool instead of keeping dedicated worker threads alive in background.
        val availableProcessorsCount = runCatching { Runtime.getRuntime().availableProcessors() }.getOrDefault(1)
        val threadCount = 1.coerceAtLeast(availableProcessorsCount / 2)
        dispatcher = Dispatchers.IO.limitedParallelism(threadCount)
        shrinkNonAdaptiveIcons = HailData.synthesizeAdaptiveIcons
    }

    private fun get(packageName: String, userId: Int, size: Int): Bitmap? {
        return lruCache[Triple(packageName, userId, size)]
    }

    private fun put(packageName: String, userId: Int, size: Int, bitmap: Bitmap) {
        if (get(packageName, userId, size) == null) {
            lruCache.put(Triple(packageName, userId, size), bitmap)
        }
    }

    fun clear() {
        lruCache.evictAll()
        synchronized(appIconLoaders) { appIconLoaders.clear() }
        IconPack.clearCache()
    }

    fun trimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            clear()
        } else {
            lruCache.trimToSize(lruCache.maxSize() / 2)
        }
    }

    fun evictPackageIcon(packageName: String) {
        lruCache.snapshot().keys.filter { it.first == packageName }.forEach { lruCache.remove(it) }
    }

    fun evictShortcutIcon(shortcutId: String) {
        val prefix = "shortcut:$shortcutId"
        lruCache.snapshot().keys.filter { it.first == prefix }.forEach { lruCache.remove(it) }
    }

    fun getOrLoadShortcutBitmap(context: Context, shortcut: HomeShortcut, size: Int): Bitmap? {
        val key = "shortcut:${shortcut.id}"
        get(key, HPackages.myUserId, size)?.let { return it }
        val bmp = HailData.loadShortcutIconBitmap(shortcut)
            ?: shortcut.targetPackage.takeIf { it.isNotEmpty() }
                ?.let { HPackages.getApplicationInfoOrNull(it) }
                ?.let { getOrLoadBitmap(context, it, HPackages.myUserId, size) }
        if (bmp != null) put(key, HPackages.myUserId, size, bmp)
        return bmp
    }

    @JvmStatic
    fun loadShortcutBitmapAsync(
        context: Context,
        shortcut: HomeShortcut,
        view: ImageView,
        setColorFilter: Boolean = false,
        iconSize: Int? = null
    ): Job {
        val keyTag = "shortcut:${shortcut.id}"
        view.tag = keyTag
        return launch {
            val size = iconSize ?: view.measuredWidth.let {
                if (it > 0) it else context.resources.getDimensionPixelSize(R.dimen.app_icon_size)
            }
            get(keyTag, HPackages.myUserId, size)?.let { cachedBitmap ->
                if (view.tag != keyTag) return@launch
                view.setImageBitmap(cachedBitmap)
                view.colorFilter = if (setColorFilter) cf else null
                return@launch
            }
            val bitmap = try {
                withContext(dispatcher) { getOrLoadShortcutBitmap(context, shortcut, size) }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Throwable) {
                null
            }
            if (view.tag != keyTag) return@launch
            if (bitmap != null) {
                view.setImageBitmap(bitmap)
            } else {
                view.setImageDrawable(if (HTarget.O) context.packageManager.defaultActivityIcon else null)
            }
            view.colorFilter = if (setColorFilter) cf else null
        }
    }

    @SuppressLint("NewApi")
    fun getOrLoadDefaultBitmap(context: Context, info: ApplicationInfo, size: Int): Bitmap {
        val loader = synchronized(appIconLoaders) {
            var existing = appIconLoaders[size]
            if (existing == null || shrinkNonAdaptiveIcons != HailData.synthesizeAdaptiveIcons) {
                shrinkNonAdaptiveIcons = HailData.synthesizeAdaptiveIcons
                existing = AppIconLoader(size, shrinkNonAdaptiveIcons, context.applicationContext)
                appIconLoaders[size] = existing
            }
            existing
        }
        return IconPack.loadIcon(info.packageName, size) ?: loader.loadIcon(info, false)
    }

    @SuppressLint("NewApi")
    fun getOrLoadBitmap(context: Context, info: ApplicationInfo, userId: Int, size: Int): Bitmap {
        val cachedBitmap = get(info.packageName, userId, size)
        if (cachedBitmap != null) {
            return cachedBitmap
        }
        val bitmap = HailData.loadCustomAppIconBitmap(info.packageName)
            ?: getOrLoadDefaultBitmap(context, info, size)
        put(info.packageName, userId, size, bitmap)
        return bitmap
    }

    @JvmStatic
    fun loadIconBitmapAsync(
        context: Context,
        info: ApplicationInfo,
        userId: Int,
        view: ImageView,
        setColorFilter: Boolean = false,
        iconSize: Int? = null
    ): Job {
        view.tag = info.packageName
        return launch {
            val size = iconSize ?: view.measuredWidth.let {
                if (it > 0) it else context.resources.getDimensionPixelSize(R.dimen.app_icon_size)
            }
            if (shrinkNonAdaptiveIcons != HailData.synthesizeAdaptiveIcons) {
                shrinkNonAdaptiveIcons = HailData.synthesizeAdaptiveIcons
                lruCache.evictAll()
            } else {
                val cachedBitmap = get(info.packageName, userId, size)
                if (cachedBitmap != null) {
                    if (view.tag != info.packageName) return@launch
                    view.setImageBitmap(cachedBitmap)
                    view.colorFilter = if (setColorFilter) cf else null
                    return@launch
                }
            }

            val bitmap = try {
                withContext(dispatcher) {
                    getOrLoadBitmap(context, info, userId, size)
                }
            } catch (e: CancellationException) {
                // do nothing if canceled
                return@launch
            } catch (e: Throwable) {
                null
            }

            if (view.tag != info.packageName) return@launch
            if (bitmap != null) {
                view.setImageBitmap(bitmap)
            } else {
                view.setImageDrawable(if (HTarget.O) context.packageManager.defaultActivityIcon else null)
            }
            view.colorFilter = if (setColorFilter) cf else null
        }
    }

    @JvmStatic
    fun loadFolderBitmapAsync(
        context: Context,
        folder: HomeFolder,
        view: ImageView,
        setColorFilter: Boolean = false,
        iconSize: Int? = null
    ): Job {
        val isNight = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val previewSig = buildString {
            append(folder.id).append(':').append(isNight).append(':')
            append(HailData.grayscaleIcon).append(':').append(HailData.frozenIconAlpha).append(':')
            folder.appPackages.take(4).forEach { pkg ->
                val frozen = AppManager.isAppFrozen(pkg)
                val custom = HailData.getAppInfo(pkg)?.customIconFile ?: ""
                append(pkg).append('#').append(frozen).append('#').append(custom).append(',')
            }
            folder.resolveShortcuts().take(4).forEach { sc ->
                val frozen = sc.targetPackage.isNotEmpty() && AppManager.isAppFrozen(sc.targetPackage)
                append("sc:").append(sc.id).append('#').append(frozen).append('#').append(sc.iconFileName ?: "").append(',')
            }
        }
        val keyTag = "folder:$previewSig"
        view.tag = keyTag
        return launch {
            val size = iconSize ?: view.measuredWidth.let {
                if (it > 0) it else context.resources.getDimensionPixelSize(R.dimen.app_icon_size)
            }
            get(keyTag, HPackages.myUserId, size)?.let { cached ->
                if (view.tag != keyTag) return@launch
                view.setImageBitmap(cached)
                view.colorFilter = if (setColorFilter) cf else null
                return@launch
            }
            val bitmap = try {
                withContext(dispatcher) {
                    renderFolderPreviewBitmap(context, folder, size, isNight)
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Throwable) {
                null
            }
            if (view.tag != keyTag) return@launch
            if (bitmap != null) {
                put(keyTag, HPackages.myUserId, size, bitmap)
                view.setImageBitmap(bitmap)
            } else {
                view.setImageDrawable(if (HTarget.O) context.packageManager.defaultActivityIcon else null)
            }
            view.colorFilter = if (setColorFilter) cf else null
        }
    }

    fun renderFolderPreviewBitmap(
        context: Context,
        folder: HomeFolder,
        size: Int,
        isNight: Boolean = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    ): Bitmap {
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        val density = context.resources.displayMetrics.density
        val inset = (2f * density).coerceAtMost(size * 0.06f)
        val rect = RectF(inset, inset, size - inset, size - inset)
        val corner = size * 0.24f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isNight) 0xEB222833.toInt() else 0xEBE3EAF4.toInt()
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isNight) 0x3DFFFFFF else 0x597C8FA6
            style = Paint.Style.STROKE
            strokeWidth = (1.25f * density).coerceAtLeast(1.5f)
        }
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        canvas.drawRoundRect(rect, corner, corner, borderPaint)

        val entries = buildList {
            folder.resolveApps().forEach { info ->
                add(info to null)
            }
            folder.resolveShortcuts().forEach { sc ->
                add(null to sc)
            }
        }.take(4)

        val pad = size * 0.16f
        val gap = size * 0.08f
        val cellSize = ((size - pad * 2f - gap) / 2f).coerceAtLeast(8f)
        val cellPx = cellSize.toInt().coerceAtLeast(1)
        val cellCorner = cellSize * 0.24f
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val clipPath = Path()

        entries.forEachIndexed { idx, (appInfo, shortcut) ->
            val col = idx % 2
            val row = idx / 2
            val left = pad + col * (cellSize + gap)
            val top = pad + row * (cellSize + gap)
            val dest = RectF(left, top, left + cellSize, top + cellSize)

            val frozen: Boolean
            val bmp: Bitmap?
            if (appInfo != null) {
                frozen = AppManager.isAppFrozen(appInfo.packageName)
                bmp = appInfo.applicationInfo?.let {
                    runCatching { getOrLoadBitmap(context, it, HPackages.myUserId, cellPx) }.getOrNull()
                }
            } else if (shortcut != null) {
                frozen = shortcut.targetPackage.isNotEmpty() && AppManager.isAppFrozen(shortcut.targetPackage)
                bmp = runCatching { getOrLoadShortcutBitmap(context, shortcut, cellPx) }.getOrNull()
            } else {
                frozen = false
                bmp = null
            }

            if (bmp != null) {
                clipPath.reset()
                clipPath.addRoundRect(dest, cellCorner, cellCorner, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(clipPath)
                iconPaint.colorFilter = if (frozen && HailData.grayscaleIcon) cf else null
                iconPaint.alpha = if (frozen) (HailData.frozenIconAlpha * 255).toInt().coerceIn(50, 255) else 255
                canvas.drawBitmap(bmp, null, dest, iconPaint)
                canvas.restore()
            }
        }
        return out
    }
}