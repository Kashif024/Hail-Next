package com.hailnext.app.work

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.services.AutoFreezeService
import com.hailnext.app.utils.HSystem

class AutoFreezeWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val screenOffTriggered = inputData.getBoolean(HailData.ACTION_LOCK, true)
        if ((screenOffTriggered && HailData.isAutoFreezePaused)
            || (screenOffTriggered && HSystem.isInteractive(applicationContext))
            || isSkipWhileCharging(applicationContext)
        ) return Result.success() // Not stopping the AutoFreezeService here. The worker will run at some point. Then we'll stop the Service
        val activeNotifs = if (HailData.skipNotifyingApp) AutoFreezeService.getActiveNotificationPackages() else emptySet()
        val mediaPkgs = if (HailData.skipPlayingMedia) HSystem.getPlayingMediaPackages(applicationContext) else emptySet()
        val foregroundPkg = if (HailData.skipForegroundApp) HSystem.getForegroundPackage(applicationContext) else null
        val keepAliveDeps = HailData.checkedList
            .filter { main ->
                !AppManager.isAppFrozen(main.packageName) &&
                    isKeptActive(main, foregroundPkg, activeNotifs, mediaPkgs)
            }
            .flatMapTo(mutableSetOf()) { AppManager.getSupportingPackages(it.packageName) }
        val checkedList = HailData.checkedList.filter {
            !isSkipApp(it, foregroundPkg, activeNotifs, mediaPkgs, keepAliveDeps)
        }
        val result = AppManager.setListFrozen(true, *checkedList.toTypedArray())
        return if (result == null) {
            Result.failure()
        } else {
            AutoFreezeService.clearTrackedApps()
            app.setAutoFreezeService()
            Result.success()
        }
    }

    private fun isSkipWhileCharging(context: Context): Boolean =
        HailData.skipWhileCharging && HSystem.isCharging(context)

    private fun isKeptActive(
        appInfo: AppInfo,
        foregroundPkg: String?,
        activeNotifs: Set<String>,
        mediaPkgs: Set<String>
    ): Boolean = appInfo.whitelisted ||
        (HailData.skipForegroundApp && foregroundPkg == appInfo.packageName) ||
        (HailData.skipNotifyingApp && appInfo.packageName in activeNotifs) ||
        (HailData.skipPlayingMedia && appInfo.packageName in mediaPkgs)

    private fun isSkipApp(
        appInfo: AppInfo,
        foregroundPkg: String?,
        activeNotifs: Set<String>,
        mediaPkgs: Set<String>,
        keepAliveDeps: Set<String>
    ): Boolean = AppManager.isAppFrozen(appInfo.packageName) ||
        appInfo.packageName in keepAliveDeps ||
        isKeptActive(appInfo, foregroundPkg, activeNotifs, mediaPkgs)
}