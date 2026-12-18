package com.hailnext.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.isVisible
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HailData.visibleHomeTags
import com.hailnext.app.databinding.FragmentHomeBinding
import com.hailnext.app.extensions.applyDefaultInsetter
import com.hailnext.app.extensions.isLandscape
import com.hailnext.app.extensions.isRtl
import com.hailnext.app.extensions.paddingRelative
import com.hailnext.app.ui.main.MainFragment
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator

class HomeFragment : MainFragment() {
    var multiselect: Boolean = false
    val selectedList: MutableList<AppInfo> = mutableListOf()
    private var _binding: FragmentHomeBinding? = null
    val binding get() = _binding!!
    private var tabMediator: TabLayoutMediator? = null
    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            visibleHomeTags.getOrNull(position)?.let { HailData.activeTagId = it.second }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        val homeTags = visibleHomeTags
        updateTabsVisibility(false)
        binding.pager.adapter = HomeAdapter(this)
        tabMediator = TabLayoutMediator(binding.tabs, binding.pager) { tab, position ->
            val tagEntry = visibleHomeTags.getOrNull(position) ?: return@TabLayoutMediator
            configureTab(tab, tagEntry, position)
        }.apply { attach() }
        val initialIndex = homeTags.indexOfFirst { it.second == HailData.activeTagId }.coerceAtLeast(0)
        if (initialIndex > 0) binding.pager.setCurrentItem(initialIndex, false)
        homeTags.getOrNull(initialIndex)?.let { HailData.activeTagId = it.second }
        binding.pager.registerOnPageChangeCallback(pageChangeCallback)
        binding.tabsContainer.applyDefaultInsetter { paddingRelative(isRtl, start = !activity.isLandscape, end = true) }
        return binding.root
    }

    fun setPagerUserInputEnabled(enabled: Boolean) {
        _binding?.pager?.isUserInputEnabled = enabled
    }

    /** Shows or hides the Home pill tab strip based on search state and visible tag count. */
    fun updateTabsVisibility(searching: Boolean) {
        val b = _binding ?: return
        b.tabsContainer.isVisible = !searching && visibleHomeTags.size > 1
    }

    private fun configureTab(tab: TabLayout.Tab, tagEntry: Pair<String, Int>, position: Int) {
        tab.text = tagEntry.first
        tab.icon = null
        // Bypass Material TabView's 24dp icon box and forced 8dp marginEnd by drawing a compact start drawable.
        findTabTextView(tab.view)?.let { label ->
            label.maxLines = 1
            if (HailData.isTagKeepFrozen(tagEntry.second)) {
                val shield = ContextCompat.getDrawable(requireContext(), R.drawable.ic_tab_shield)?.mutate()?.also {
                    DrawableCompat.setTint(
                        it,
                        MaterialColors.getColor(tab.view, androidx.appcompat.R.attr.colorPrimary)
                    )
                }
                label.setCompoundDrawablesRelativeWithIntrinsicBounds(shield, null, null, null)
                label.compoundDrawablePadding = (2.5f * resources.displayMetrics.density).toInt()
            } else {
                label.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
                label.compoundDrawablePadding = 0
            }
        }
        tab.view.setOnLongClickListener {
            if (isResumed) {
                binding.pager.setCurrentItem(position, false)
                showEditTagDialog(tagEntry.second)
            }
            true
        }
    }

    private fun findTabTextView(view: View): TextView? {
        if (view is TextView) return view
        val group = view as? ViewGroup ?: return null
        for (i in 0 until group.childCount) {
            findTabTextView(group.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** Updates tab icons and child grids after toggling per-tag settings without recreating pages. */
    fun refreshTabIndicators() {
        val b = _binding ?: return
        val visible = visibleHomeTags
        visible.forEachIndexed { index, entry ->
            b.tabs.getTabAt(index)?.let { configureTab(it, entry, index) }
        }
        childFragmentManager.fragments.forEach {
            if (it is PagerFragment && it.view != null) it.refreshData()
        }
    }

    /** Refreshes visible Home tabs and child fragments after tag edits, reorders, or visibility toggles. */
    fun syncTags(selectTagId: Int? = null) {
        val b = _binding ?: return
        b.pager.adapter?.notifyDataSetChanged()
        val visible = visibleHomeTags
        val searching = childFragmentManager.fragments.any { it is PagerFragment && it.isSearching }
        updateTabsVisibility(searching)
        val targetId = selectTagId ?: HailData.activeTagId
        val targetIdx = visible.indexOfFirst { it.second == targetId }.coerceAtLeast(0)
        b.pager.setCurrentItem(targetIdx, false)
        visible.getOrNull(targetIdx)?.let { HailData.activeTagId = it.second }
        childFragmentManager.fragments.forEach {
            if (it is PagerFragment && it.view != null) it.refreshData()
        }
    }

    fun showEditTagDialog(tagId: Int) =
        TagManager.showEditTagDialog(activity, layoutInflater, tagId) { targetId ->
            syncTags(selectTagId = targetId)
        }

    fun showManageTagsDialog() {
        val currentTagId = visibleHomeTags.getOrNull(binding.pager.currentItem)?.second
        TagManager.showManageTagsDialog(activity, layoutInflater, currentTagId) { targetId ->
            syncTags(selectTagId = targetId)
        }
    }

    override fun onDestroyView() {
        _binding?.pager?.unregisterOnPageChangeCallback(pageChangeCallback)
        tabMediator?.detach()
        tabMediator = null
        multiselect = false
        selectedList.clear()
        super.onDestroyView()
        _binding = null
    }
}