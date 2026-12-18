package com.hailnext.app.ui.home

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.hailnext.app.app.HailData.visibleHomeTags

class HomeAdapter(fragment: HomeFragment) : FragmentStateAdapter(fragment) {
    override fun getItemCount(): Int = visibleHomeTags.size

    override fun getItemId(position: Int): Long = visibleHomeTags[position].second.toLong()

    override fun containsItem(itemId: Long): Boolean = visibleHomeTags.any { it.second.toLong() == itemId }

    override fun createFragment(position: Int): Fragment =
        PagerFragment.newInstance(visibleHomeTags[position].second)
}