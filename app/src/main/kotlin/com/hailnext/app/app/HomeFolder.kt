package com.hailnext.app.app

import java.util.UUID

/**
 * User-created Home grid folder grouping multiple Hail apps and/or shortcuts within tags.
 */
data class HomeFolder(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    val tagIdList: MutableList<Int> = mutableListOf(0),
    val appPackages: MutableList<String> = mutableListOf(),
    val shortcutIds: MutableList<String> = mutableListOf(),
    var pinned: Boolean = false
) {
    val totalCount: Int get() = appPackages.size + shortcutIds.size

    fun resolveApps(): List<AppInfo> = appPackages.mapNotNull { HailData.getAppInfo(it) }

    fun resolveShortcuts(): List<HomeShortcut> = shortcutIds.mapNotNull { HailData.getShortcut(it) }

    override fun equals(other: Any?): Boolean = other is HomeFolder && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
