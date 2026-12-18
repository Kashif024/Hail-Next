package com.hailnext.app

import android.app.Activity
import android.app.Application
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.receiver.BootCompletedReceiver
import com.hailnext.app.receiver.PackageRemovedReceiver
import com.hailnext.app.services.AutoFreezeService
import com.hailnext.app.ui.api.FileOpenerActivity
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HDhizuku
import com.hailnext.app.utils.HLog
import com.hailnext.app.utils.HTarget
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import org.lsposed.hiddenapibypass.HiddenApiBypass

class HailApp : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        if (HTarget.P) runCatching { HiddenApiBypass.setHiddenApiExemptions("") }
        // DirtyDataUpdater.update(app)
        DynamicColors.applyToActivitiesIfAvailable(
            this,
            DynamicColorsOptions.Builder()
                .setPrecondition { _, _ -> HailData.dynamicColor }
                .build()
        )
        if (!HTarget.S) setAppTheme(HailData.appTheme)
        if (HailData.workingMode.startsWith(HailData.DHIZUKU)) HDhizuku.init()
        setFileOpenerEnabled()
        setPackageRemovedReceiverEnabled()
        setBootKillReceiverEnabled()
        registerUiLifecycleTrimCallbacks()
    }

    private fun registerUiLifecycleTrimCallbacks() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var startedActivities = 0

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit

            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                hasVisibleActivity = startedActivities > 0
            }

            override fun onActivityStopped(activity: Activity) {
                if (startedActivities > 0) startedActivities--
                hasVisibleActivity = startedActivities > 0
                if (!hasVisibleActivity && !activity.isChangingConfigurations) {
                    AppIconCache.clear()
                }
            }
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        AppIconCache.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        AppIconCache.clear()
    }

    fun setAutoFreezeService(
        autoFreezeAfterLock: Boolean = HailData.autoFreezeAfterLock,
        context: Context = app,
        autoFreezeOnExit: Boolean = HailData.autoFreezeOnExit,
        autoFreezeNewApps: String = HailData.autoFreezeNewApps,
        killOnExternalLaunch: Boolean = HailData.killOnExternalLaunch,
        killMethod: String = HailData.killMethod
    ) {
        val needsUnfrozenCheck = autoFreezeAfterLock || autoFreezeOnExit
        val hasUnfrozenApp = needsUnfrozenCheck && HailData.checkedList.any {
            !it.whitelisted && it.packageName != packageName &&
                it.applicationInfo?.let { ai -> AppManager.activeFreezeAction(it.packageName, ai) == null } == true
        }
        val needsLock = autoFreezeAfterLock && (hasUnfrozenApp || HailData.isAutoFreezePaused)
        val needsExit = autoFreezeOnExit && hasUnfrozenApp
        val needsNewApp = autoFreezeNewApps != HailData.NEW_APP_NONE
        val needsExternalKill = killOnExternalLaunch &&
            killMethod != HailData.KILL_METHOD_NONE &&
            HailData.hasAnyKillOnLaunchRules()
        val start = needsLock || needsExit || needsNewApp || needsExternalKill
        val intent = Intent(app, AutoFreezeService::class.java)
        if (start) {
            setAutoFreezeServiceEnabled(true)
            AutoFreezeService.instanceOrNull?.let { service ->
                service.refreshNotification()
                service.updateScreenReceiverRegistration(autoFreezeAfterLock)
                service.updatePackageReceiverRegistration()
                service.ensureExitMonitorState()
            } ?: runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { HLog.e(it) }
        } else {
            stopService(intent)
            setAutoFreezeServiceEnabled(false)
        }
    }

    fun setAutoFreezeServiceEnabled(enabled: Boolean) {
        syncComponentEnabled(AutoFreezeService::class.java, enabled, defaultEnabled = true)
    }

    /** Enables or disables the exported File Opener proxy activity without redundant component broadcasts. */
    fun setFileOpenerEnabled(enabled: Boolean = HailData.fileOpenerEnabled) {
        syncComponentEnabled(FileOpenerActivity::class.java, enabled, defaultEnabled = false)
    }

    /** Enables or disables uninstall cleanup broadcasts when automatic removal is toggled. */
    fun setPackageRemovedReceiverEnabled(enabled: Boolean = HailData.removeUninstalledApps) {
        syncComponentEnabled(PackageRemovedReceiver::class.java, enabled, defaultEnabled = true)
    }

    /** Enables or disables boot-time kill broadcasts unless boot targets and a kill method are configured. */
    fun setBootKillReceiverEnabled(
        enabled: Boolean = HailData.killMethod != HailData.KILL_METHOD_NONE && HailData.getKillOnBootPackages().isNotEmpty()
    ) {
        syncComponentEnabled(BootCompletedReceiver::class.java, enabled, defaultEnabled = true)
    }

    private fun syncComponentEnabled(componentClass: Class<*>, enabled: Boolean, defaultEnabled: Boolean) {
        val component = ComponentName(app, componentClass)
        val currentState = packageManager.getComponentEnabledSetting(component)
        val currentlyEnabled = when (currentState) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> defaultEnabled
        }
        if (currentlyEnabled != enabled) {
            packageManager.setComponentEnabledSetting(
                component,
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    fun setAppTheme(theme: String) {
        if (HTarget.S) getSystemService<UiModeManager>()!!.setApplicationNightMode(
            when (theme) {
                HailData.THEME_LIGHT -> UiModeManager.MODE_NIGHT_NO
                HailData.THEME_DARK -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
        else AppCompatDelegate.setDefaultNightMode(
            when (theme) {
                HailData.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                HailData.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }


    companion object {
        lateinit var app: HailApp private set

        @Volatile
        var hasVisibleActivity: Boolean = false
            private set
    }
}