package com.hailnext.app.ui.home

import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HomeFolder
import com.hailnext.app.app.HomeShortcut

/**
 * Unified Home grid item representing a managed Hail app, pinned shortcut, or user-created folder.
 */
sealed interface HomeItem {
    val stableId: String
    val label: CharSequence
    val tagIdList: List<Int>
    val state: AppInfo.State
    val targetPackage: String
    val pinned: Boolean

    data class App(val appInfo: AppInfo) : HomeItem {
        override val stableId: String get() = "app:${appInfo.packageName}"
        override val label: CharSequence get() = appInfo.name
        override val tagIdList: List<Int> get() = appInfo.tagIdList
        override val state: AppInfo.State get() = appInfo.state
        override val targetPackage: String get() = appInfo.packageName
        override val pinned: Boolean get() = appInfo.pinned
    }

    data class Shortcut(val shortcut: HomeShortcut) : HomeItem {
        override val stableId: String get() = "sc:${shortcut.id}"
        override val label: CharSequence get() = shortcut.label
        override val tagIdList: List<Int> get() = shortcut.tagIdList
        override val state: AppInfo.State get() = shortcut.state
        override val targetPackage: String get() = shortcut.targetPackage
        override val pinned: Boolean get() = false
    }

    data class Folder(val folder: HomeFolder) : HomeItem {
        override val stableId: String get() = "fld:${folder.id}"
        override val label: CharSequence get() = folder.name
        override val tagIdList: List<Int> get() = folder.tagIdList
        override val state: AppInfo.State
            get() {
                val pkgs = buildList {
                    folder.appPackages.forEach { add(it) }
                    folder.resolveShortcuts().forEach { sc ->
                        if (sc.targetPackage.isNotEmpty()) add(sc.targetPackage)
                    }
                }
                if (pkgs.isEmpty()) return AppInfo.State.UNFROZEN
                val installed = pkgs.filter { com.hailnext.app.utils.HPackages.getApplicationInfoOrNull(it) != null }
                return if (installed.isNotEmpty() && installed.all { AppManager.isAppFrozen(it) }) {
                    AppInfo.State.FROZEN
                } else {
                    AppInfo.State.UNFROZEN
                }
            }
        override val targetPackage: String get() = ""
        override val pinned: Boolean get() = folder.pinned
    }

    fun activeFreezeAction(): String? = when (this) {
        is Folder -> {
            if (state != AppInfo.State.FROZEN) null
            else {
                val pkgs = folder.appPackages + folder.resolveShortcuts().mapNotNull {
                    it.targetPackage.takeIf { p -> p.isNotEmpty() }
                }
                pkgs.firstNotNullOfOrNull { AppManager.activeFreezeAction(it) }
            }
        }
        else -> targetPackage.takeIf { it.isNotEmpty() }?.let { AppManager.activeFreezeAction(it) }
    }
}
