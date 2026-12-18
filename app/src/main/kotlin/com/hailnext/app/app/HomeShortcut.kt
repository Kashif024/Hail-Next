package com.hailnext.app.app

import com.hailnext.app.utils.HPackages

/**
 * User-pinned Android app sub-shortcut or ACTION_CREATE_SHORTCUT entry stored inside Hail Next Home tabs.
 */
data class HomeShortcut(
    val id: String,
    var label: String,
    val targetPackage: String,
    val intentUri: String,
    val shortcutId: String? = null,
    val tagIdList: MutableList<Int> = mutableListOf(0),
    var iconFileName: String? = null
) {
    val state: AppInfo.State
        get() = when {
            targetPackage.isEmpty() -> AppInfo.State.UNFROZEN
            HPackages.getApplicationInfoOrNull(targetPackage) == null -> AppInfo.State.NOT_FOUND
            AppManager.isAppFrozen(targetPackage) -> AppInfo.State.FROZEN
            else -> AppInfo.State.UNFROZEN
        }

    override fun equals(other: Any?): Boolean = other is HomeShortcut && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
