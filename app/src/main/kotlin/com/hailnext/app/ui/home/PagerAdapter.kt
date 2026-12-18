package com.hailnext.app.ui.home

import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HPackages.myUserId
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Job

class PagerAdapter(
    private val selectedList: List<AppInfo>,
    private val flags: MutableMap<String, Int> = mutableMapOf()
) : ListAdapter<HomeItem, PagerAdapter.ViewHolder>(HomeDiff(selectedList, flags)) {
    private val activeJobs = linkedSetOf<Job>()
    private var lastIconSize: Float = HailData.homeIconSize
    private var lastHideLabels: Boolean = HailData.hideHomeLabels
    private var lastFontSize: Float = HailData.homeFontSize
    private var lastGrayscaleIcon: Boolean = HailData.grayscaleIcon
    private var lastFrozenAlpha: Float = HailData.frozenIconAlpha
    private var lastWorkingMode: String = HailData.workingMode
    lateinit var onItemClickListener: OnItemClickListener
    lateinit var onItemLongClickListener: OnItemLongClickListener

    /** Rebinds visible tiles cleanly when Home visual preferences changed in Settings. */
    fun syncVisualPrefs() {
        val iconSize = HailData.homeIconSize
        val hideLabels = HailData.hideHomeLabels
        val fontSize = HailData.homeFontSize
        val grayscaleIcon = HailData.grayscaleIcon
        val frozenAlpha = HailData.frozenIconAlpha
        val workingMode = HailData.workingMode
        if (iconSize != lastIconSize ||
            hideLabels != lastHideLabels ||
            fontSize != lastFontSize ||
            grayscaleIcon != lastGrayscaleIcon ||
            frozenAlpha != lastFrozenAlpha ||
            workingMode != lastWorkingMode
        ) {
            lastIconSize = iconSize
            lastHideLabels = hideLabels
            lastFontSize = fontSize
            lastGrayscaleIcon = grayscaleIcon
            lastFrozenAlpha = frozenAlpha
            lastWorkingMode = workingMode
            if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder = ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_home, parent, false)
    )

    override fun onViewRecycled(holder: ViewHolder) {
        holder.loadIconJob?.cancel()
        holder.loadIconJob = null
        super.onViewRecycled(holder)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = currentList[position]
        val activeAction = item.activeFreezeAction()
        val frozen = activeAction != null
        val selected = item is HomeItem.App && item.appInfo in selectedList
        flags[item.stableId] = item.getFlag(selectedList, activeAction)
        holder.itemView.run {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            setBackgroundResource(if (selected) R.drawable.bg_home_item_selected else 0)
            setOnClickListener { onItemClickListener.onItemClick(item) }
            setOnLongClickListener {
                if (!isInTouchMode) onItemLongClickListener.onItemLongClick(item) else false
            }
            val iconDp = HailData.homeIconSize
            val iconSizePx = (context.resources.displayMetrics.density * iconDp).toInt().coerceAtLeast(1)
            val iconPad = (iconSizePx * 0.08f).toInt()
            holder.loadIconJob?.cancel()
            holder.loadIconJob = null
            findViewById<ImageView>(R.id.app_icon).run {
                if (layoutParams.width != iconSizePx || layoutParams.height != iconSizePx) {
                    layoutParams = layoutParams.apply {
                        width = iconSizePx
                        height = iconSizePx
                    }
                }
                setPadding(iconPad, iconPad, iconPad, iconPad)
                alpha = if (frozen) HailData.frozenIconAlpha else 1f
                when (item) {
                    is HomeItem.App -> {
                        val ai = item.appInfo.applicationInfo
                        if (ai != null) {
                            val job = AppIconCache.loadIconBitmapAsync(
                                context,
                                ai,
                                myUserId,
                                this,
                                HailData.grayscaleIcon && frozen,
                                iconSizePx
                            )
                            holder.loadIconJob = job
                            activeJobs.add(job)
                            job.invokeOnCompletion { activeJobs.remove(job) }
                        } else {
                            tag = null
                            setImageDrawable(context.packageManager.defaultActivityIcon)
                            colorFilter = null
                        }
                    }

                    is HomeItem.Shortcut -> {
                        val job = AppIconCache.loadShortcutBitmapAsync(
                            context,
                            item.shortcut,
                            this,
                            HailData.grayscaleIcon && frozen,
                            iconSizePx
                        )
                        holder.loadIconJob = job
                        activeJobs.add(job)
                        job.invokeOnCompletion { activeJobs.remove(job) }
                    }

                    is HomeItem.Folder -> {
                        val job = AppIconCache.loadFolderBitmapAsync(
                            context,
                            item.folder,
                            this,
                            HailData.grayscaleIcon && frozen,
                            iconSizePx
                        )
                        holder.loadIconJob = job
                        activeJobs.add(job)
                        job.invokeOnCompletion { activeJobs.remove(job) }
                    }
                }
            }
            findViewById<View>(R.id.badge_frozen).isVisible = frozen
            if (frozen) {
                val badgeTint = ContextCompat.getColor(context, AppManager.freezeBadgeColorRes(activeAction))
                ImageViewCompat.setImageTintList(
                    findViewById(R.id.badge_frozen_icon),
                    ColorStateList.valueOf(badgeTint)
                )
            }
            findViewById<View>(R.id.badge_whitelist).isVisible =
                (item as? HomeItem.App)?.appInfo?.whitelisted == true
            findViewById<View>(R.id.badge_keep_frozen).isVisible =
                (item as? HomeItem.App)?.appInfo?.effectiveKeepFrozen == true
            findViewById<View>(R.id.badge_selected).isVisible = selected
            findViewById<TextView>(R.id.app_name).run {
                isVisible = !HailData.hideHomeLabels
                if (!HailData.hideHomeLabels) {
                    text = item.label
                    isEnabled = !HailData.grayscaleIcon || !frozen
                    setTextColor(
                        MaterialColors.getColor(
                            this,
                            when {
                                selected -> com.google.android.material.R.attr.colorOnSecondaryContainer
                                item.state == AppInfo.State.NOT_FOUND -> androidx.appcompat.R.attr.colorError
                                frozen -> com.google.android.material.R.attr.colorOnSurfaceVariant
                                else -> com.google.android.material.R.attr.colorOnSurface
                            }
                        )
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, HailData.homeFontSize)
                }
            }
        }
    }

    fun onDestroy() {
        activeJobs.toList().forEach { it.cancel() }
        activeJobs.clear()
    }

    private class HomeDiff(
        private val selectedList: List<AppInfo>, private val flags: Map<String, Int>
    ) : DiffUtil.ItemCallback<HomeItem>() {
        override fun areItemsTheSame(oldItem: HomeItem, newItem: HomeItem): Boolean =
            oldItem.stableId == newItem.stableId

        override fun areContentsTheSame(oldItem: HomeItem, newItem: HomeItem): Boolean =
            flags[oldItem.stableId] == newItem.getFlag(selectedList, newItem.activeFreezeAction())
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        var loadIconJob: Job? = null
    }

    interface OnItemClickListener {
        fun onItemClick(item: HomeItem)
    }

    interface OnItemLongClickListener {
        fun onItemLongClick(item: HomeItem): Boolean
    }
}

private fun HomeItem.getFlag(selectedList: List<AppInfo>, activeAction: String? = null): Int {
    val appInfo = (this as? HomeItem.App)?.appInfo
    val whitelisted = appInfo?.whitelisted == true
    val keepFrozen = appInfo?.effectiveKeepFrozen == true
    val isSelected = appInfo != null && appInfo in selectedList
    val extraHash = when (this) {
        is HomeItem.App -> {
            var h = (activeAction ?: appInfo?.freezeMethod)?.hashCode() ?: 0
            h = 31 * h + (appInfo?.name?.hashCode() ?: 0)
            h = 31 * h + (appInfo?.customIconFile?.hashCode() ?: 0)
            h
        }
        is HomeItem.Shortcut -> ((activeAction?.hashCode() ?: 0) * 31) +
            shortcut.label.hashCode() + (shortcut.iconFileName?.hashCode() ?: 0)
        is HomeItem.Folder -> {
            var h = folder.name.hashCode()
            h = 31 * h + (activeAction?.hashCode() ?: 0)
            folder.appPackages.take(4).forEach { pkg ->
                h = 31 * h + pkg.hashCode()
                h = 31 * h + (if (AppManager.isAppFrozen(pkg)) 1 else 0)
                h = 31 * h + (HailData.getAppInfo(pkg)?.customIconFile?.hashCode() ?: 0)
            }
            folder.resolveShortcuts().take(4).forEach { sc ->
                h = 31 * h + sc.id.hashCode()
                h = 31 * h + (if (sc.targetPackage.isNotEmpty() && AppManager.isAppFrozen(sc.targetPackage)) 1 else 0)
                h = 31 * h + (sc.iconFileName?.hashCode() ?: 0)
            }
            h
        }
    }
    return (1 shl state.ordinal) or
        isSelected.shl(3) or
        whitelisted.shl(4) or
        keepFrozen.shl(5) or
        (extraHash shl 6)
}

private fun Boolean.shl(bitCount: Int) = if (this) 1 shl bitCount else 0
