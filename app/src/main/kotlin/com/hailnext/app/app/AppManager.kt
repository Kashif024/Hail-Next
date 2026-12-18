package com.hailnext.app.app

import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.annotation.ColorRes
import androidx.core.content.getSystemService
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.services.AutoFreezeService
import com.hailnext.app.utils.*
import com.hailnext.app.widget.HailAppWidgetProvider
import com.rosan.dhizuku.api.Dhizuku
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object AppManager {
    private const val KILL_LAUNCH_DEBOUNCE_MS = 4000L
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastKillTriggerTime = ConcurrentHashMap<String, Long>()

    data class LaunchUnfreezeResult(
        val success: Boolean,
        val unfrozenMain: Boolean,
        val unfrozenSupporting: List<String>
    )

    data class LaunchPrepResult(
        val launchIntent: Intent?,
        val permissionDenied: Boolean,
        val changed: Boolean
    )
    val lockScreen: Boolean
        get() = with(HailData.workingMode) {
            when {
                startsWith(HailData.OWNER) -> HPolicy.lockScreen
                startsWith(HailData.DHIZUKU) -> HDhizuku.lockScreen
                startsWith(HailData.SU) || startsWith(HailData.JAILBREAK) -> HShell.lockScreen
                startsWith(HailData.SHIZUKU) -> HShizuku.lockScreen
                else -> false
            }
        }

    fun actionDisplayRes(action: String?): Int = when (action) {
        HailData.STOP -> R.string.method_stop
        HailData.DISABLE -> R.string.method_disable
        HailData.HIDE -> R.string.method_hide
        HailData.SUSPEND -> R.string.method_suspend
        else -> R.string.action_default_mode
    }

    /** Returns freeze action suffixes supported by [mode]. */
    fun supportedActions(mode: String = HailData.workingMode): List<String> = when {
        mode.startsWith(HailData.OWNER) ||
            mode.startsWith(HailData.DHIZUKU) ||
            mode.startsWith(HailData.ISLAND) -> listOf(HailData.HIDE, HailData.SUSPEND)

        mode.startsWith(HailData.SHIZUKU) ||
            mode.startsWith(HailData.SU) -> listOf(HailData.STOP, HailData.DISABLE, HailData.HIDE, HailData.SUSPEND)

        mode.startsWith(HailData.PRIVAPP) -> listOf(HailData.STOP, HailData.DISABLE)
        mode.startsWith(HailData.JAILBREAK) -> listOf(HailData.DISABLE)
        else -> emptyList()
    }

    private fun modePrefix(mode: String = HailData.workingMode): String =
        mode.substringBefore('_').let { if (it == mode) "" else "${it}_" }

    private fun defaultAction(mode: String = HailData.workingMode): String =
        mode.substringAfter('_', "")

    /** Resolves effective freeze action for [packageName] (app override -> tag override -> global working mode). */
    fun resolveFreezeAction(packageName: String): String {
        val supported = supportedActions()
        if (supported.isEmpty()) return defaultAction()
        val info = HailData.getAppInfo(packageName)
        info?.freezeMethod?.takeIf { it in supported }?.let { return it }
        info?.tagIdList?.forEach { tagId ->
            HailData.getTagFreezeMethod(tagId)?.takeIf { it in supported }?.let { return it }
        }
        return defaultAction()
    }

    fun resolveEffectiveMode(packageName: String): String {
        val prefix = modePrefix()
        val action = resolveFreezeAction(packageName)
        return if (prefix.isNotEmpty() && action.isNotEmpty()) prefix + action else HailData.workingMode
    }

    /** Returns the active freeze action keeping [packageName] frozen, or null when unfrozen. */
    fun activeFreezeAction(packageName: String, appInfo: ApplicationInfo? = null): String? {
        val info = appInfo ?: HPackages.getApplicationInfoOrNull(packageName) ?: return null
        val preferred = resolveFreezeAction(packageName)
        val hidden = HPackages.isAppHidden(info)
        val disabled = HPackages.isAppDisabled(info)
        val suspended = HPackages.isAppSuspended(info)
        val stopped = preferred == HailData.STOP && HPackages.isAppStopped(info)
        return when {
            preferred == HailData.HIDE && hidden -> HailData.HIDE
            preferred == HailData.DISABLE && disabled -> HailData.DISABLE
            preferred == HailData.SUSPEND && suspended -> HailData.SUSPEND
            stopped -> HailData.STOP
            hidden -> HailData.HIDE
            disabled -> HailData.DISABLE
            suspended -> HailData.SUSPEND
            else -> null
        }
    }

    @ColorRes
    fun freezeBadgeColorRes(action: String?): Int = when (action) {
        HailData.HIDE -> R.color.badge_freeze_hide
        HailData.SUSPEND -> R.color.badge_freeze_suspend
        HailData.DISABLE -> R.color.badge_freeze_disable
        HailData.STOP -> R.color.badge_freeze_stop
        else -> R.color.badge_freeze_default
    }

    fun isAppFrozen(packageName: String): Boolean = activeFreezeAction(packageName) != null

    /**
     * Recursively collects supporting package names for [packageName] in dependency-first order,
     * safely guarding against cycles.
     */
    fun getSupportingPackages(packageName: String): List<String> {
        val visited = linkedSetOf(packageName)
        val ordered = mutableListOf<String>()
        fun visit(pkg: String) {
            val deps = HailData.getAppInfo(pkg)?.supportingApps ?: return
            deps.forEach { dep ->
                if (visited.add(dep)) {
                    visit(dep)
                    ordered.add(dep)
                }
            }
        }
        visit(packageName)
        return ordered
    }

    /**
     * Unfreezes frozen supporting apps for [packageName] first, then unfreezes [packageName].
     */
    fun unfreezeForLaunch(packageName: String): LaunchUnfreezeResult {
        val unfrozenDeps = mutableListOf<String>()
        getSupportingPackages(packageName).forEach { dep ->
            val depInfo = HPackages.getApplicationInfoOrNull(dep) ?: return@forEach
            if (activeFreezeAction(dep, depInfo) != null) {
                if (!setAppFrozenInternal(dep, false, depInfo)) {
                    if (unfrozenDeps.isNotEmpty()) HailAppWidgetProvider.updateWidgets(app)
                    return LaunchUnfreezeResult(false, false, unfrozenDeps)
                }
                unfrozenDeps.add(dep)
            }
        }
        var unfrozenMain = false
        val mainInfo = HPackages.getApplicationInfoOrNull(packageName)
        if (mainInfo != null && activeFreezeAction(packageName, mainInfo) != null) {
            if (!setAppFrozenInternal(packageName, false, mainInfo)) {
                if (unfrozenDeps.isNotEmpty()) HailAppWidgetProvider.updateWidgets(app)
                return LaunchUnfreezeResult(false, false, unfrozenDeps)
            }
            unfrozenMain = true
        }
        if (unfrozenMain || unfrozenDeps.isNotEmpty()) {
            HailAppWidgetProvider.updateWidgets(app)
        }
        return LaunchUnfreezeResult(true, unfrozenMain, unfrozenDeps)
    }

    /**
     * Unfreezes [packageName] and its supporting apps, updates Auto-Freeze tracking,
     * and prepares Island/widget state before launching an external intent.
     */
    fun prepareForExternalLaunch(packageName: String): LaunchPrepResult {
        val res = unfreezeForLaunch(packageName)
        if (!res.success) {
            return LaunchPrepResult(null, permissionDenied = true, changed = res.unfrozenSupporting.isNotEmpty())
        }
        clearBackgroundRestrictionIfNeeded(packageName)
        res.unfrozenSupporting.forEach { clearBackgroundRestrictionIfNeeded(it) }
        val changed = res.unfrozenMain || res.unfrozenSupporting.isNotEmpty()
        if (changed) app.setAutoFreezeService()
        AutoFreezeService.trackLaunchedApp(packageName, res.unfrozenSupporting)
        triggerKillOnLaunch(packageName)
        if (HailData.workingMode == HailData.MODE_ISLAND_HIDE) {
            HIsland.ensureLaunchIntentExists(packageName)
        }
        return LaunchPrepResult(null, permissionDenied = false, changed = changed)
    }

    /** Clears AppOps background restriction previously set by [killApp] when an app is explicitly launched or unfrozen. */
    fun clearBackgroundRestrictionIfNeeded(packageName: String) {
        if (!HailData.isBackgroundRestrictedByKill(packageName)) return
        if (!HTarget.P) {
            HailData.markBackgroundRestrictedByKill(packageName, false)
            return
        }
        if (HShizuku.isReady() && HShizuku.setAppRestricted(packageName, false)) {
            HailData.markBackgroundRestrictedByKill(packageName, false)
        }
    }

    fun allowBackground(packageName: String): Boolean {
        if (!HTarget.P) {
            HailData.markBackgroundRestrictedByKill(packageName, false)
            return true
        }
        if (!HShizuku.isReady()) return false
        return HShizuku.setAppRestricted(packageName, false).also {
            if (it) HailData.markBackgroundRestrictedByKill(packageName, false)
        }
    }

    fun canKillApps(): Boolean = when (HailData.killMethod) {
        HailData.KILL_METHOD_SHIZUKU -> HShizuku.isReady()
        HailData.KILL_METHOD_DHIZUKU -> HDhizuku.isReady()
        HailData.KILL_METHOD_AUTO -> HShizuku.isReady() || HDhizuku.isReady()
        else -> false
    }

    private fun killWithShizuku(packageName: String): Boolean {
        if (!HShizuku.isReady()) return false
        val stopped = HShizuku.forceStopApp(packageName)
        if (stopped) {
            if (HailData.killRestrictBackground && HTarget.P && HShizuku.setAppRestricted(packageName, true)) {
                HailData.markBackgroundRestrictedByKill(packageName, true)
            }
            runCatching { app.getSystemService<ActivityManager>()?.killBackgroundProcesses(packageName) }
        }
        return stopped
    }

    /** Kills [packageName] and restricts background execution using the configured secondary kill method. */
    fun killApp(packageName: String): Boolean {
        if (packageName == BuildConfig.APPLICATION_ID) return false
        val dhizukuPkg = runCatching { Dhizuku.getOwnerPackageName() }.getOrNull()
        if (packageName == dhizukuPkg) return false
        HPackages.getApplicationInfoOrNull(packageName) ?: return false
        return when (HailData.killMethod) {
            HailData.KILL_METHOD_SHIZUKU -> killWithShizuku(packageName)
            HailData.KILL_METHOD_DHIZUKU -> HDhizuku.killApp(packageName)
            HailData.KILL_METHOD_AUTO -> when {
                HShizuku.isReady() -> killWithShizuku(packageName)
                HDhizuku.isReady() -> HDhizuku.killApp(packageName)
                else -> false
            }
            else -> false
        }
    }

    /** Kills all specified [appInfo] targets, returning count/single-name summary or null if unauthorized. */
    fun killList(vararg appInfo: AppInfo): String? {
        val excludeMe = appInfo.filter { it.packageName != BuildConfig.APPLICATION_ID }
        var i = 0
        var denied = false
        var name = String()
        excludeMe.forEach {
            if (killApp(it.packageName)) {
                i++
                name = it.name.toString()
            } else if (it.applicationInfo != null) {
                denied = true
            }
        }
        return if (denied && i == 0) null else if (i == 1) name else i.toString()
    }

    /** Fires configured kill-on-launch targets asynchronously when [packageName] is launched. */
    fun triggerKillOnLaunch(packageName: String) {
        if (HailData.killMethod == HailData.KILL_METHOD_NONE) return
        val targets = HailData.getKillOnLaunchTargets(packageName).filter {
            it.isNotEmpty() && it != packageName && it != BuildConfig.APPLICATION_ID
        }
        if (targets.isEmpty()) return
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastKillTriggerTime[packageName] ?: 0L
        if (now - prev < KILL_LAUNCH_DEBOUNCE_MS) return
        lastKillTriggerTime[packageName] = now
        backgroundScope.launch {
            targets.forEach { target -> killApp(target) }
        }
    }

    /** Unfreezes [packageName] along with supporting apps, tracks Auto-Freeze on Exit, and resolves launch Intent. */
    fun prepareForLaunch(packageName: String): LaunchPrepResult {
        val base = prepareForExternalLaunch(packageName)
        if (base.permissionDenied) return base
        val launchIntent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) HShortcuts.addDynamicShortcut(packageName)
        return base.copy(launchIntent = launchIntent)
    }

    fun setListFrozen(frozen: Boolean, vararg appInfo: AppInfo): String? {
        val excludeMe = appInfo.filter { it.packageName != BuildConfig.APPLICATION_ID }
        var i = 0
        var denied = false
        var name = String()
        when (HailData.workingMode) {
            // call setListFrozen for some batch-style working mode here
            // fallback to setAppFrozen otherwise
            else -> {
                excludeMe.forEach {
                    val result = if (frozen) {
                        setAppFrozenInternal(it.packageName, true)
                    } else {
                        val depRes = unfreezeForLaunch(it.packageName)
                        depRes.success
                    }
                    when {
                        result -> {
                            i++
                            name = it.name.toString()
                        }

                        it.applicationInfo != null -> denied = true
                    }
                }
            }
        }
        if (i > 0) HailAppWidgetProvider.updateWidgets(app)
        return if (denied && i == 0) null else if (i == 1) name else i.toString()
    }

    fun setAppFrozen(packageName: String, frozen: Boolean): Boolean =
        if (frozen) {
            setAppFrozenInternal(packageName, true).also {
                if (it) HailAppWidgetProvider.updateWidgets(app)
            }
        } else {
            unfreezeForLaunch(packageName).success
        }

    private fun setAppFrozenInternal(
        packageName: String,
        frozen: Boolean,
        appInfo: ApplicationInfo? = null
    ): Boolean {
        if (packageName == BuildConfig.APPLICATION_ID) return false
        if (frozen) return setAppFrozenForMode(resolveEffectiveMode(packageName), packageName, true)

        val info = appInfo ?: HPackages.getApplicationInfoOrNull(packageName)
        val prefix = modePrefix()
        val supported = supportedActions()
        var unfrozen = false
        if (HailData.HIDE in supported && (info?.let(HPackages::isAppHidden) ?: HPackages.isAppHidden(packageName))) {
            if (setAppFrozenForMode(prefix + HailData.HIDE, packageName, false)) unfrozen = true
        }
        if (HailData.SUSPEND in supported && (info?.let(HPackages::isAppSuspended) ?: HPackages.isAppSuspended(packageName))) {
            if (setAppFrozenForMode(prefix + HailData.SUSPEND, packageName, false)) unfrozen = true
        }
        if (HailData.DISABLE in supported && (info?.let(HPackages::isAppDisabled) ?: HPackages.isAppDisabled(packageName))) {
            if (setAppFrozenForMode(prefix + HailData.DISABLE, packageName, false)) unfrozen = true
        }
        val finalResult = unfrozen || setAppFrozenForMode(resolveEffectiveMode(packageName), packageName, false)
        if (finalResult) clearBackgroundRestrictionIfNeeded(packageName)
        return finalResult
    }

    private fun setAppFrozenForMode(mode: String, packageName: String, frozen: Boolean): Boolean =
        when (mode) {
            HailData.MODE_OWNER_HIDE -> HPolicy.setAppHidden(packageName, frozen)
            HailData.MODE_OWNER_SUSPEND -> HPolicy.setAppSuspended(packageName, frozen)
            HailData.MODE_DHIZUKU_HIDE -> HDhizuku.setAppHidden(packageName, frozen)
            HailData.MODE_DHIZUKU_SUSPEND -> HDhizuku.setAppSuspended(packageName, frozen)
            HailData.MODE_SU_STOP -> !frozen || HShell.forceStopApp(packageName)
            HailData.MODE_SU_DISABLE -> HShell.setAppDisabled(packageName, frozen)
            HailData.MODE_SU_HIDE -> HShell.setAppHidden(packageName, frozen)
            HailData.MODE_SU_SUSPEND -> HShell.setAppSuspended(packageName, frozen)
            HailData.MODE_SHIZUKU_STOP -> !frozen || HShizuku.forceStopApp(packageName)
            HailData.MODE_SHIZUKU_DISABLE -> HShizuku.setAppDisabled(packageName, frozen)
            HailData.MODE_SHIZUKU_HIDE -> HShizuku.setAppHidden(packageName, frozen)
            HailData.MODE_SHIZUKU_SUSPEND -> HShizuku.setAppSuspended(packageName, frozen)
            HailData.MODE_ISLAND_HIDE -> HIsland.setAppHidden(packageName, frozen)
            HailData.MODE_ISLAND_SUSPEND -> HIsland.setAppSuspended(packageName, frozen)
            HailData.MODE_PRIVAPP_STOP -> !frozen || HPackages.forceStopApp(packageName)
            HailData.MODE_JAILBREAK_DISABLE, HailData.MODE_PRIVAPP_DISABLE ->
                HPackages.setAppDisabled(packageName, frozen)

            else -> false
        }

    fun uninstallApp(packageName: String): Boolean = with(HailData.workingMode) {
        if (
            (startsWith(HailData.OWNER) && HPolicy.uninstallApp(packageName))
            || (startsWith(HailData.DHIZUKU) && HDhizuku.uninstallApp(packageName))
            || ((startsWith(HailData.SU) || startsWith(HailData.JAILBREAK)) && HShell.uninstallApp(packageName))
            || (startsWith(HailData.SHIZUKU) && HShizuku.uninstallApp(packageName))
        )
            return true
        HUI.startActivity(Intent.ACTION_DELETE, HPackages.packageUri(packageName))
        false
    }

    fun reinstallApp(packageName: String): Boolean = with(HailData.workingMode) {
        when {
            startsWith(HailData.SU) || startsWith(HailData.JAILBREAK) -> HShell.reinstallApp(packageName)
            startsWith(HailData.SHIZUKU) -> HShizuku.reinstallApp(packageName)
            else -> false
        }
    }

    suspend fun execute(command: String): Pair<Int, String?> = withContext(Dispatchers.IO) {
        with(HailData.workingMode) {
            when {
                startsWith(HailData.SU) || startsWith(HailData.JAILBREAK) -> HShell.execute(command, true)
                startsWith(HailData.SHIZUKU) -> HShizuku.execute(command)
                else -> 0 to null
            }
        }
    }
}