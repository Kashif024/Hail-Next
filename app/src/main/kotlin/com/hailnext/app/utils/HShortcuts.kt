package com.hailnext.app.utils

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailApi.addTag
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HomeShortcut
import com.hailnext.app.ui.api.TagFolderActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.appiconloader.AppIconLoader
import java.util.UUID

object HShortcuts {
    private const val EXTRA_PIN_TOKEN = "pin_token"
    private const val PIN_FALLBACK_TIMEOUT_MS = 20_000L
    private const val RESUME_CANCEL_GRACE_MS = 550L

    private var activeBatchCleanup: (() -> Unit)? = null

    private val iconLoader by lazy {
        AppIconLoader(
            app.resources.getDimensionPixelSize(R.dimen.app_icon_size),
            HailData.synthesizeAdaptiveIcons,
            app
        )
    }

    fun buildPackageShortcut(
        applicationInfo: ApplicationInfo?,
        id: String,
        label: CharSequence,
        intent: Intent
    ): ShortcutInfoCompat {
        val icon = applicationInfo?.let { info ->
            HailData.loadCustomAppIconBitmap(info.packageName)?.let {
                bitmapToShortcutIcon(it)
            } ?: IconPack.loadIconDrawable(info.packageName)?.let {
                toLauncherShortcutIcon(it)
            } ?: runCatching {
                toLauncherShortcutIcon(info.loadIcon(app.packageManager))
            }.getOrNull() ?: bitmapToShortcutIcon(iconLoader.loadIcon(info))
        } ?: getDrawableIcon(app.packageManager.defaultActivityIcon)
        return buildShortcut(icon, id, label, intent)
    }

    fun buildDrawableShortcut(
        drawable: Drawable,
        id: String,
        label: CharSequence,
        intent: Intent
    ): ShortcutInfoCompat = buildShortcut(toLauncherShortcutIcon(drawable), id, label, intent)

    fun buildShortcut(
        icon: IconCompat,
        id: String,
        label: CharSequence,
        intent: Intent
    ): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(app, id).setIcon(icon).setShortLabel(label).setIntent(intent).build()

    /** Renders a stacked folder icon preview from up to 4 installed apps in [tagId]. */
    fun buildTagFolderBitmap(tagId: Int): Bitmap {
        val size = 192
        val out = createBitmap(size, size)
        val canvas = Canvas(out)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6DCE7F5.toInt()
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA6A84A4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val bgRect = RectF(10f, 10f, size - 10f, size - 10f)
        canvas.drawRoundRect(bgRect, 42f, 42f, bgPaint)
        canvas.drawRoundRect(bgRect, 42f, 42f, borderPaint)

        val previewApps = HailData.checkedList
            .filter { tagId in it.tagIdList && it.applicationInfo != null }
            .sortedWith(NameComparator)
            .take(4)

        if (previewApps.isEmpty()) {
            AppCompatResources.getDrawable(app, R.drawable.ic_round_frozen_shortcut)?.let { drawable ->
                drawable.setBounds(48, 48, size - 48, size - 48)
                drawable.draw(canvas)
            }
            return out
        }

        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF7F9FF.toInt()
            style = Paint.Style.FILL
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x44000000
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val count = previewApps.size
        for (k in (count - 1) downTo 0) {
            val appInfo = previewApps[k].applicationInfo ?: continue
            val cardSize = when (count) {
                1 -> 124f
                2 -> 106f - k * 10f
                else -> 98f - k * 9f
            }
            val cx = when (count) {
                1 -> size / 2f
                2 -> 78f + k * 34f
                else -> 74f + k * 19f
            }
            val cy = when (count) {
                1 -> size / 2f
                2 -> 110f - k * 24f
                else -> 114f - k * 17f
            }
            val half = cardSize / 2f
            val cardRect = RectF(cx - half, cy - half, cx + half, cy + half)
            val corner = cardSize * 0.24f
            canvas.drawRoundRect(cardRect, corner, corner, cardBgPaint)
            canvas.drawRoundRect(cardRect, corner, corner, cardBorderPaint)

            val pad = cardSize * 0.1f
            val iconPx = (cardSize - pad * 2f).toInt().coerceAtLeast(32)
            val rawBmp = AppIconCache.getOrLoadBitmap(app, appInfo, HPackages.myUserId, iconPx)
            val scaled = if (rawBmp.width == iconPx && rawBmp.height == iconPx) rawBmp else rawBmp.scale(iconPx, iconPx)
            iconPaint.alpha = if (k == 0) 255 else (238 - k * 12).coerceAtLeast(180)
            canvas.drawBitmap(scaled, cx - iconPx / 2f, cy - iconPx / 2f, iconPaint)
        }
        return out
    }

    fun buildTagFolderShortcut(tagId: Int, tagName: String): ShortcutInfoCompat {
        val intent = HailApi.getIntentForTag(HailApi.ACTION_OPEN_TAG_FOLDER, tagName)
            .addTag(tagName)
            .putExtra(HailData.KEY_TAG_ID, tagId)
            .setClass(app, TagFolderActivity::class.java)
        return buildShortcut(
            IconCompat.createWithBitmap(buildTagFolderBitmap(tagId)),
            "tag_folder_$tagId",
            tagName,
            intent
        )
    }

    fun pinTagFolderShortcut(tagId: Int, tagName: String): Boolean =
        pinShortcut(buildTagFolderShortcut(tagId, tagName))

    /**
     * Prompts to add [tagId] to the home screen either as a single stacked-icon folder popup
     * or by sequentially pinning every installed app in the tag.
     */
    fun showAddTagToHomeDialog(activity: ComponentActivity, tagId: Int) {
        val tagPair = HailData.tags.find { it.second == tagId } ?: return
        val tagName = tagPair.first
        val tagApps = HailData.checkedList
            .filter { tagId in it.tagIdList && it.applicationInfo != null }
            .sortedWith(NameComparator)
        val options = arrayOf(
            activity.getString(R.string.add_tag_folder_option),
            activity.getString(R.string.add_tag_all_apps_option, tagApps.size)
        )
        MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.action_add_tag_home_title, tagName))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pinTagFolderShortcut(tagId, tagName)
                    1 -> {
                        if (tagApps.isEmpty()) {
                            HUI.showToast(R.string.nothing_here)
                            return@setItems
                        }
                        pinAppShortcutsSequentially(
                            activity,
                            tagApps.map { info ->
                                info to HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, info.packageName)
                            }
                        ) { pinned, total, _ ->
                            if (pinned > 0) {
                                HUI.showToast(
                                    activity.getString(R.string.msg_pinned_batch_result, pinned, total),
                                    true
                                )
                            }
                        }
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun addPinShortcut(icon: Drawable, id: String, label: CharSequence, intent: Intent) {
        addPinShortcut(getDrawableIcon(icon), id, label, intent)
    }

    fun addPinShortcut(appInfo: AppInfo, id: String, label: CharSequence, intent: Intent) {
        pinShortcut(buildPackageShortcut(appInfo.applicationInfo, id, label, intent))
    }

    /** Pins a Hail-managed shortcut onto the user's Android launcher, routing launch via Hail Next so frozen target apps auto-unfreeze. */
    fun pinHomeShortcut(shortcut: HomeShortcut): Boolean {
        val bitmap = HailData.loadShortcutIconBitmap(shortcut)
            ?: shortcut.targetPackage.takeIf { it.isNotEmpty() }
                ?.let { HPackages.getApplicationInfoOrNull(it) }
                ?.let { AppIconCache.getOrLoadBitmap(app, it, HPackages.myUserId, 192) }
        val icon = bitmap?.let { bitmapToShortcutIcon(it) }
            ?: getDrawableIcon(app.packageManager.defaultActivityIcon)
        val intent = HailApi.getIntentForShortcut(shortcut.id)
        return pinShortcut(buildShortcut(icon, "hail_sc_${shortcut.id}", shortcut.label, intent))
    }

    private fun addPinShortcut(icon: IconCompat, id: String, label: CharSequence, intent: Intent) {
        pinShortcut(buildShortcut(icon, id, label, intent))
    }

    private fun pinShortcut(shortcut: ShortcutInfoCompat): Boolean =
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(app)) {
            ShortcutManagerCompat.requestPinShortcut(app, shortcut, null)
            true
        } else {
            HUI.showToast(
                R.string.operation_failed, app.getString(R.string.action_add_pin_shortcut)
            )
            false
        }

    /**
     * Sequentially pins [items] one-by-one so Android O+ launchers do not drop rapid pin requests,
     * detecting user cancellations when the launcher dialog closes back to [activity] without pinning.
     */
    fun pinAppShortcutsSequentially(
        activity: ComponentActivity,
        items: List<Pair<AppInfo, Intent>>,
        onComplete: (pinned: Int, total: Int, cancelled: Boolean) -> Unit = { _, _, _ -> }
    ) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(app)) {
            HUI.showToast(R.string.operation_failed, app.getString(R.string.action_add_pin_shortcut))
            onComplete(0, items.size, false)
            return
        }
        if (items.isEmpty()) {
            onComplete(0, 0, false)
            return
        }
        activeBatchCleanup?.invoke()

        val handler = Handler(Looper.getMainLooper())
        if (!HTarget.O || items.size == 1) {
            var pinned = 0
            items.forEachIndexed { idx, (info, intent) ->
                handler.postDelayed({
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        val sc = buildPackageShortcut(info.applicationInfo, info.packageName, info.name, intent)
                        if (ShortcutManagerCompat.requestPinShortcut(app, sc, null)) pinned++
                        if (idx == items.lastIndex) onComplete(pinned, items.size, false)
                    }
                }, idx * 120L)
            }
            return
        }

        var index = 0
        var pinnedCount = 0
        var finished = false
        var currentReceiver: BroadcastReceiver? = null
        var timeoutRunnable: Runnable? = null
        var cancelCheckRunnable: Runnable? = null
        var activeToken: String? = null
        var pausedForDialog = false

        lateinit var lifecycleObserver: LifecycleEventObserver

        fun clearPendingStep() {
            timeoutRunnable?.let(handler::removeCallbacks)
            timeoutRunnable = null
            cancelCheckRunnable?.let(handler::removeCallbacks)
            cancelCheckRunnable = null
            currentReceiver?.let { rcv ->
                runCatching { activity.unregisterReceiver(rcv) }
            }
            currentReceiver = null
            activeToken = null
            pausedForDialog = false
        }

        fun finishBatch(cancelled: Boolean) {
            if (finished) return
            finished = true
            clearPendingStep()
            activity.lifecycle.removeObserver(lifecycleObserver)
            activeBatchCleanup = null
            onComplete(pinnedCount, items.size, cancelled)
        }

        fun requestNext() {
            if (finished || activity.isFinishing || activity.isDestroyed) {
                finishBatch(true)
                return
            }
            if (index >= items.size) {
                finishBatch(false)
                return
            }
            clearPendingStep()
            val (info, intent) = items[index]
            val token = UUID.randomUUID().toString()
            activeToken = token
            val action = "${BuildConfig.APPLICATION_ID}.SHORTCUT_PINNED"
            val callbackIntent = Intent(action)
                .setPackage(app.packageName)
                .putExtra(EXTRA_PIN_TOKEN, token)

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, rcvIntent: Intent) {
                    if (rcvIntent.getStringExtra(EXTRA_PIN_TOKEN) != token || finished) return
                    pinnedCount++
                    index++
                    clearPendingStep()
                    handler.postDelayed({ requestNext() }, 160L)
                }
            }
            currentReceiver = receiver
            ContextCompat.registerReceiver(
                activity,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_EXPORTED
            )

            timeoutRunnable = Runnable {
                if (activeToken == token && !finished) {
                    index++
                    requestNext()
                }
            }.also { handler.postDelayed(it, PIN_FALLBACK_TIMEOUT_MS) }

            val pendingIntent = PendingIntent.getBroadcast(
                activity,
                token.hashCode(),
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val shortcut = buildPackageShortcut(info.applicationInfo, info.packageName, info.name, intent)
            if (!ShortcutManagerCompat.requestPinShortcut(activity, shortcut, pendingIntent.intentSender)) {
                index++
                requestNext()
            }
        }

        lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> if (activeToken != null) pausedForDialog = true
                Lifecycle.Event.ON_RESUME -> {
                    val tokenAtResume = activeToken
                    if (pausedForDialog && tokenAtResume != null && !finished) {
                        pausedForDialog = false
                        cancelCheckRunnable?.let(handler::removeCallbacks)
                        cancelCheckRunnable = Runnable {
                            if (activeToken == tokenAtResume && !finished) {
                                val remaining = items.size - (index + 1)
                                clearPendingStep()
                                if (remaining <= 0) {
                                    finishBatch(true)
                                } else {
                                    MaterialAlertDialogBuilder(activity)
                                        .setTitle(R.string.pin_batch_paused_title)
                                        .setMessage(
                                            activity.getString(
                                                R.string.pin_batch_paused_msg,
                                                pinnedCount,
                                                items.size,
                                                remaining
                                            )
                                        )
                                        .setPositiveButton(R.string.action_continue) { _, _ ->
                                            index++
                                            requestNext()
                                        }
                                        .setNegativeButton(android.R.string.cancel) { _, _ ->
                                            finishBatch(true)
                                        }
                                        .setOnCancelListener { finishBatch(true) }
                                        .show()
                                }
                            }
                        }.also { handler.postDelayed(it, RESUME_CANCEL_GRACE_MS) }
                    }
                }

                Lifecycle.Event.ON_DESTROY -> finishBatch(true)
                else -> {}
            }
        }

        activeBatchCleanup = { finishBatch(true) }
        activity.lifecycle.addObserver(lifecycleObserver)
        requestNext()
    }

    fun addDynamicShortcut(packageName: String) {
        if (HailData.biometricLogin) return
        val applicationInfo = HPackages.getApplicationInfoOrNull(packageName)
        val shortcut = buildPackageShortcut(
            applicationInfo,
            packageName.hashCode().toString(), // Make id different from pin
            applicationInfo?.loadLabel(app.packageManager) ?: packageName,
            HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, packageName)
        )
        ShortcutManagerCompat.pushDynamicShortcut(app, shortcut)
        addDynamicShortcutAction(HailData.dynamicShortcutAction)
    }

    fun addDynamicShortcutAction(action: String) {
        if (action == HailData.ACTION_NONE) return
        val id = when (action) {
            HailData.ACTION_FREEZE_ALL -> HailApi.ACTION_FREEZE_ALL
            HailData.ACTION_FREEZE_NON_WHITELISTED -> HailApi.ACTION_FREEZE_NON_WHITELISTED
            HailData.ACTION_LOCK -> HailApi.ACTION_LOCK
            HailData.ACTION_LOCK_FREEZE -> HailApi.ACTION_LOCK_FREEZE
            else -> HailApi.ACTION_UNFREEZE_ALL
        }
        val icon = when (action) {
            HailData.ACTION_FREEZE_ALL, HailData.ACTION_FREEZE_NON_WHITELISTED -> R.drawable.ic_round_frozen_shortcut
            HailData.ACTION_LOCK, HailData.ACTION_LOCK_FREEZE -> R.drawable.ic_outline_lock_shortcut
            else -> R.drawable.ic_round_unfrozen_shortcut
        }
        val label = when (action) {
            HailData.ACTION_FREEZE_ALL -> R.string.action_freeze_all
            HailData.ACTION_FREEZE_NON_WHITELISTED -> R.string.action_freeze_non_whitelisted
            HailData.ACTION_LOCK -> R.string.action_lock
            HailData.ACTION_LOCK_FREEZE -> R.string.action_lock_freeze
            else -> R.string.action_unfreeze_all
        }
        val shortcut = buildDrawableShortcut(
            AppCompatResources.getDrawable(app, icon)!!,
            id,
            app.getString(label),
            Intent(id).setPackage(app.packageName)
        )
        ShortcutManagerCompat.pushDynamicShortcut(app, shortcut)
    }

    fun removeAllDynamicShortcuts() {
        ShortcutManagerCompat.removeAllDynamicShortcuts(app)
    }

    private fun getDrawableIcon(drawable: Drawable): IconCompat =
        toLauncherShortcutIcon(drawable)

    private fun toLauncherShortcutIcon(drawable: Drawable): IconCompat {
        if (HTarget.O && drawable is AdaptiveIconDrawable && drawable.background != null) {
            val size = 288
            val out = createBitmap(size, size)
            val canvas = Canvas(out)
            drawable.background?.let { bg ->
                bg.setBounds(0, 0, size, size)
                bg.draw(canvas)
            }
            drawable.foreground?.let { fg ->
                fg.setBounds(0, 0, size, size)
                fg.draw(canvas)
            }
            return IconCompat.createWithAdaptiveBitmap(out)
        }
        return bitmapToShortcutIcon(getBitmapFromDrawable(drawable))
    }

    private fun bitmapToShortcutIcon(bitmap: Bitmap): IconCompat {
        if (!HTarget.O) return IconCompat.createWithBitmap(bitmap)
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return IconCompat.createWithBitmap(bitmap)

        val src = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
        else bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return IconCompat.createWithBitmap(bitmap)

        val cornersOpaque = listOf(
            Color.alpha(src[1.coerceAtMost(w - 1), 1.coerceAtMost(h - 1)]),
            Color.alpha(src[(w - 2).coerceAtLeast(0), 1.coerceAtMost(h - 1)]),
            Color.alpha(src[1.coerceAtMost(w - 1), (h - 2).coerceAtLeast(0)]),
            Color.alpha(src[(w - 2).coerceAtLeast(0), (h - 2).coerceAtLeast(0)])
        ).all { it >= 235 }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (cornersOpaque) {
            val size = 288
            val out = createBitmap(size, size)
            Canvas(out).drawBitmap(src, null, RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
            return IconCompat.createWithAdaptiveBitmap(out)
        }

        var totalSamples = 0
        var opaqueSamples = 0
        var centerSamples = 0
        var centerOpaque = 0
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                totalSamples++
                val isCenter = x in (w * 3 / 10)..(w * 7 / 10) && y in (h * 3 / 10)..(h * 7 / 10)
                if (isCenter) centerSamples++
                val px = src[x, y]
                if (Color.alpha(px) >= 200) {
                    opaqueSamples++
                    rSum += Color.red(px)
                    gSum += Color.green(px)
                    bSum += Color.blue(px)
                    if (isCenter) centerOpaque++
                }
            }
        }
        val totalRatio = if (totalSamples > 0) opaqueSamples.toFloat() / totalSamples else 0f
        val centerRatio = if (centerSamples > 0) centerOpaque.toFloat() / centerSamples else 0f

        if (opaqueSamples > 0 && totalRatio >= 0.45f && centerRatio >= 0.65f) {
            val avgColor = Color.rgb(
                (rSum / opaqueSamples).toInt(),
                (gSum / opaqueSamples).toInt(),
                (bSum / opaqueSamples).toInt()
            )
            val size = 288
            val out = createBitmap(size, size)
            val canvas = Canvas(out)
            canvas.drawColor(avgColor)
            val bleedExpand = size * 0.26f
            canvas.drawBitmap(
                src,
                null,
                RectF(-bleedExpand, -bleedExpand, size + bleedExpand, size + bleedExpand),
                paint
            )
            val inset = size * 0.09f
            canvas.drawBitmap(src, null, RectF(inset, inset, size - inset, size - inset), paint)
            return IconCompat.createWithAdaptiveBitmap(out)
        }
        return IconCompat.createWithBitmap(src)
    }

    private fun getBitmapFromDrawable(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
        return createBitmap(width, height).also {
            with(Canvas(it)) {
                drawable.setBounds(0, 0, width, height)
                drawable.draw(this)
            }
        }
    }
}