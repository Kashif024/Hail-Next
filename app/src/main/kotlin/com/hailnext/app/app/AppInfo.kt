package com.hailnext.app.app

import android.content.pm.ApplicationInfo
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.utils.HPackages

class AppInfo(
    val packageName: String,
    var pinned: Boolean = false,
    var whitelisted: Boolean = false,
    var keepFrozen: Boolean = false,
    val tagIdList: MutableList<Int> = mutableListOf(0),
    var freezeMethod: String? = null,
    val supportingApps: MutableList<String> = mutableListOf(),
    val killAppsOnLaunch: MutableList<String> = mutableListOf(),
    var customLabel: String? = null,
    var customIconFile: String? = null
) {
    enum class State { NOT_FOUND, UNFROZEN, FROZEN }

    val applicationInfo: ApplicationInfo? get() = HPackages.getApplicationInfoOrNull(packageName)
    val originalName: CharSequence get() = applicationInfo?.loadLabel(app.packageManager) ?: packageName
    val name: CharSequence get() = customLabel?.takeIf { it.isNotBlank() } ?: originalName
    val state
        get() = when {
            applicationInfo == null -> State.NOT_FOUND
            AppManager.isAppFrozen(packageName) -> State.FROZEN
            else -> State.UNFROZEN
        }
    val effectiveKeepFrozen: Boolean
        get() = keepFrozen || tagIdList.any { HailData.isTagKeepFrozen(it) }

    override fun equals(other: Any?): Boolean = other is AppInfo && other.packageName == packageName
    override fun hashCode(): Int = packageName.hashCode()
}