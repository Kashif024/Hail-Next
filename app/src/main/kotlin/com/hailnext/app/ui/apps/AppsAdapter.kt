package com.hailnext.app.ui.apps

import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.databinding.ItemAppsBinding
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HPackages
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Job

class AppsAdapter : ListAdapter<ApplicationInfo, AppsAdapter.ViewHolder>(DIFF) {

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ApplicationInfo>() {
            override fun areItemsTheSame(
                oldItem: ApplicationInfo, newItem: ApplicationInfo
            ): Boolean = oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: ApplicationInfo, newItem: ApplicationInfo): Boolean =
                oldItem.flags and ApplicationInfo.FLAG_INSTALLED == newItem.flags and ApplicationInfo.FLAG_INSTALLED
        }
    }

    lateinit var onItemClickListener: OnItemClickListener
    lateinit var onItemLongClickListener: OnItemLongClickListener
    lateinit var onItemCheckedChangeListener: OnItemCheckedChangeListener
    private val activeJobs = linkedSetOf<Job>()
    private var lastGrayscaleIcon: Boolean = HailData.grayscaleIcon
    private var lastFrozenAlpha: Float = HailData.frozenIconAlpha
    private var lastWorkingMode: String = HailData.workingMode

    fun syncVisualPrefs() {
        val grayscaleIcon = HailData.grayscaleIcon
        val frozenAlpha = HailData.frozenIconAlpha
        val workingMode = HailData.workingMode
        if (grayscaleIcon != lastGrayscaleIcon ||
            frozenAlpha != lastFrozenAlpha ||
            workingMode != lastWorkingMode
        ) {
            lastGrayscaleIcon = grayscaleIcon
            lastFrozenAlpha = frozenAlpha
            lastWorkingMode = workingMode
            if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder = ViewHolder(
        ItemAppsBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val info = currentList[position]
        holder.bindInfo(info)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.loadIconJob?.cancel()
        holder.loadIconJob = null
        super.onViewRecycled(holder)
    }

    fun onDestroy() {
        activeJobs.toList().forEach { it.cancel() }
        activeJobs.clear()
    }

    inner class ViewHolder(private val binding: ItemAppsBinding) : RecyclerView.ViewHolder(binding.root) {
        lateinit var info: ApplicationInfo
        var loadIconJob: Job? = null
        private val pkg get() = info.packageName

        /**
         * Flag that view data is being updated to avoid triggering the event.
         * */
        private var updating = false

        init {
            binding.root.apply {
                setOnClickListener {
                    onItemClickListener.onItemClick(info, bindingAdapterPosition)
                }
                setOnLongClickListener {
                    onItemLongClickListener.onItemLongClick(info, bindingAdapterPosition)
                }
            }
            binding.appStar.setOnCheckedChangeListener { button, isChecked ->
                if (!updating) {
                    onItemCheckedChangeListener.onItemCheckedChange(button, isChecked, pkg)
                    updatePillStyle(button, button.isChecked)
                    updateDescText()
                }
            }
        }

        private fun updatePillStyle(button: CompoundButton, checked: Boolean) {
            button.setTextColor(
                MaterialColors.getColor(
                    button,
                    if (checked) com.google.android.material.R.attr.colorOnSecondaryContainer
                    else com.google.android.material.R.attr.colorOnSurfaceVariant
                )
            )
        }

        private fun updateDescText() {
            val assigned = HailData.getAppInfo(pkg)?.tagIdList?.mapNotNull { id ->
                HailData.tags.find { it.second == id }?.first
            }.orEmpty()
            binding.appDesc.text = if (assigned.isNotEmpty()) "$pkg · ${assigned.joinToString(", ")}" else pkg
        }

        fun bindInfo(info: ApplicationInfo) {
            updating = true
            this.info = info
            val activeAction = AppManager.activeFreezeAction(pkg, info)
            val frozen = activeAction != null
            val checked = HailData.isChecked(pkg)

            loadIconJob?.cancel()
            loadIconJob = null
            binding.appIcon.apply {
                alpha = if (frozen) HailData.frozenIconAlpha else 1f
                val job = AppIconCache.loadIconBitmapAsync(
                    context, info, HPackages.myUserId, this, HailData.grayscaleIcon && frozen
                )
                loadIconJob = job
                activeJobs.add(job)
                job.invokeOnCompletion { activeJobs.remove(job) }
            }
            binding.badgeFrozen.isVisible = frozen
            if (frozen) {
                val badgeTint = ContextCompat.getColor(
                    binding.badgeFrozenIcon.context,
                    AppManager.freezeBadgeColorRes(activeAction)
                )
                ImageViewCompat.setImageTintList(binding.badgeFrozenIcon, ColorStateList.valueOf(badgeTint))
            }
            binding.appName.apply {
                text = info.loadLabel(context.packageManager)
                isEnabled = !HailData.grayscaleIcon || !frozen
                setTextColor(
                    MaterialColors.getColor(
                        this,
                        when {
                            HPackages.isAppUninstalled(pkg) -> androidx.appcompat.R.attr.colorError
                            frozen -> com.google.android.material.R.attr.colorOnSurfaceVariant
                            else -> com.google.android.material.R.attr.colorOnSurface
                        }
                    )
                )
            }
            binding.appDesc.apply {
                updateDescText()
                isEnabled = !HailData.grayscaleIcon || !frozen
            }
            binding.appStar.isChecked = checked
            updatePillStyle(binding.appStar, checked)
            updating = false
        }
    }

    interface OnItemClickListener {
        fun onItemClick(info: ApplicationInfo, position: Int)
    }

    interface OnItemLongClickListener {
        fun onItemLongClick(info: ApplicationInfo, position: Int): Boolean
    }

    interface OnItemCheckedChangeListener {
        fun onItemCheckedChange(buttonView: CompoundButton, isChecked: Boolean, packageName: String)
    }
}