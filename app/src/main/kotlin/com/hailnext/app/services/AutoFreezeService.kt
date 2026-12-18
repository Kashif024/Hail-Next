package com.hailnext.app.services

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import com.hailnext.app.utils.HTarget
import com.hailnext.app.ui.api.ApiActivity
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailData
import com.hailnext.app.receiver.ScreenOffReceiver
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.HSystem
import com.hailnext.app.utils.HUI
import com.rosan.dhizuku.api.Dhizuku
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

class AutoFreezeService : NotificationListenerService() {
    private val channelID = javaClass.simpleName
    private val newAppChannelID = "${javaClass.simpleName}_new_app"
    private val lockReceiver by lazy { ScreenOffReceiver() }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var exitMonitorJob: Job? = null
    private var lastObservedForegroundPkg: String? = null
    private var registeredPackageAdded = false
    private var registeredPackageRemoved = false
    private var registeredScreenOff = false
    private var registeredScreenOn = false
    private var channelsCreated = false

    private val packageEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val pkg = intent.data?.schemeSpecificPart ?: return
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED -> handleNewlyInstalledPackage(pkg)
                Intent.ACTION_PACKAGE_REMOVED -> {
                    // Static PackageRemovedReceiver already handles full uninstalls (PACKAGE_FULLY_REMOVED).
                    if (!intent.getBooleanExtra(Intent.EXTRA_DATA_REMOVED, false) &&
                        HailData.handlePackageRemovedBroadcast(intent)
                    ) {
                        app.setAutoFreezeService()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SERVICE_PAUSE -> {
                HailData.pauseAutoFreeze(60)
                return START_STICKY
            }

            ACTION_SERVICE_RESUME -> {
                HailData.resumeAutoFreeze()
                return START_STICKY
            }

            ACTION_SERVICE_ADD_FREEZE -> {
                val pkg = intent.getStringExtra(HailData.KEY_PACKAGE)
                if (pkg != null) {
                    NotificationManagerCompat.from(this).cancel(newAppNotificationId(pkg))
                    addAndFreezePackage(pkg)
                }
            }
        }
        refreshNotification()
        updateScreenReceiverRegistration()
        updatePackageReceiverRegistration()
        ensureExitMonitorState()
        return START_STICKY
    }

    /** Refreshes the persistent foreground notification to reflect active or paused state. */
    fun refreshNotification() {
        createNotificationChannels()
        val paused = HailData.isAutoFreezePaused
        val freezeAuto = PendingIntent.getActivity(
            applicationContext,
            REQ_FREEZE_AUTO,
            Intent(HailApi.ACTION_FREEZE_AUTO).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (paused) {
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(HailData.autoFreezePausedUntil))
            getString(R.string.auto_freeze_paused_until, time)
        } else {
            getString(R.string.auto_freeze_notification_title)
        }
        val builder = NotificationCompat.Builder(this, channelID)
            .setContentTitle(title)
            .setSmallIcon(R.drawable.ic_round_frozen)
            .setOngoing(true)
            .addAction(R.drawable.ic_round_frozen, getString(R.string.auto_freeze), freezeAuto)
        if (!paused && HailData.checkedList.any { it.whitelisted }) {
            val freezeNonWhitelisted = PendingIntent.getActivity(
                applicationContext,
                REQ_FREEZE_NON_WHITELISTED,
                Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                R.drawable.ic_round_frozen,
                getString(R.string.action_freeze_non_whitelisted),
                freezeNonWhitelisted
            )
        }
        val pauseResumeIntent = Intent(this, AutoFreezeService::class.java).setAction(
            if (paused) ACTION_SERVICE_RESUME else ACTION_SERVICE_PAUSE
        )
        val pauseResumePi = PendingIntent.getService(
            applicationContext,
            REQ_PAUSE_RESUME,
            pauseResumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
            if (paused) R.drawable.ic_round_unfrozen else R.drawable.ic_round_frozen,
            getString(if (paused) R.string.action_resume else R.string.action_pause_1h),
            pauseResumePi
        )
        startForeground(100, builder.build())
    }

    private fun createNotificationChannels() {
        if (channelsCreated) return
        channelsCreated = true
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(channelID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.auto_freeze))
                .build()
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(newAppChannelID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(getString(R.string.auto_freeze_new_apps))
                .build()
        )
    }

    override fun onCreate() {
        super.onCreate()
        instanceOrNull = this
        updateScreenReceiverRegistration()
        updatePackageReceiverRegistration()
    }

    fun updateScreenReceiverRegistration(autoFreezeAfterLockOverride: Boolean? = null) {
        val needLock = autoFreezeAfterLockOverride ?: HailData.autoFreezeAfterLock
        val needScreenOn = shouldMonitorExternalLaunches() ||
            (HailData.autoFreezeOnExit && trackedLaunchedApps.isNotEmpty())
        val needScreenOff = needLock || needScreenOn || HailData.autoFreezeOnExit
        if (needScreenOff == registeredScreenOff && needScreenOn == registeredScreenOn) return
        if (registeredScreenOff || registeredScreenOn) {
            runCatching { unregisterReceiver(lockReceiver) }
            registeredScreenOff = false
            registeredScreenOn = false
        }
        if (needScreenOff || needScreenOn) {
            val filter = IntentFilter().apply {
                if (needScreenOff) addAction(Intent.ACTION_SCREEN_OFF)
                if (needScreenOn) addAction(Intent.ACTION_SCREEN_ON)
            }
            ContextCompat.registerReceiver(
                this,
                lockReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            registeredScreenOff = needScreenOff
            registeredScreenOn = needScreenOn
        }
    }

    fun onScreenStateChanged(screenOn: Boolean) {
        if (screenOn) {
            ensureExitMonitorState()
        } else {
            exitMonitorJob?.cancel()
            exitMonitorJob = null
            lastObservedForegroundPkg = null
        }
    }

    fun updatePackageReceiverRegistration(removeUninstalledOverride: Boolean? = null) {
        val listenAdded = HailData.autoFreezeNewApps != HailData.NEW_APP_NONE
        val listenRemoved = removeUninstalledOverride ?: HailData.removeUninstalledApps
        if (listenAdded == registeredPackageAdded && listenRemoved == registeredPackageRemoved) return
        if (registeredPackageAdded || registeredPackageRemoved) {
            runCatching { unregisterReceiver(packageEventsReceiver) }
            registeredPackageAdded = false
            registeredPackageRemoved = false
        }
        if (listenAdded || listenRemoved) {
            val filter = IntentFilter().apply {
                if (listenAdded) addAction(Intent.ACTION_PACKAGE_ADDED)
                if (listenRemoved) addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this,
                packageEventsReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            registeredPackageAdded = listenAdded
            registeredPackageRemoved = listenRemoved
        }
    }

    private fun shouldMonitorExternalLaunches(): Boolean =
        HailData.killOnExternalLaunch &&
            HailData.killMethod != HailData.KILL_METHOD_NONE &&
            HailData.hasAnyKillOnLaunchRules()

    fun ensureExitMonitorState() {
        updateScreenReceiverRegistration()
        val monitorExit = HailData.autoFreezeOnExit && trackedLaunchedApps.isNotEmpty()
        val monitorExternalKill = shouldMonitorExternalLaunches()
        if (!monitorExit && !monitorExternalKill) {
            exitMonitorJob?.cancel()
            exitMonitorJob = null
            lastObservedForegroundPkg = null
            return
        }
        if (!HSystem.isInteractive(this) || exitMonitorJob?.isActive == true) return
        exitMonitorJob = serviceScope.launch {
            while (isActive) {
                val externalKill = shouldMonitorExternalLaunches()
                val exitTracking = HailData.autoFreezeOnExit && trackedLaunchedApps.isNotEmpty()
                if ((!externalKill && !exitTracking) || !HSystem.isInteractive(this@AutoFreezeService)) break
                val hasUsageStats = HSystem.checkOpUsageStats(this@AutoFreezeService)
                val waitMs = when {
                    !hasUsageStats -> NO_USAGE_STATS_POLL_INTERVAL_MS
                    externalKill -> KILL_POLL_INTERVAL_MS
                    else -> EXIT_POLL_INTERVAL_MS
                }
                delay(waitMs)
                if (!isActive || !HSystem.isInteractive(this@AutoFreezeService)) break
                if (HSystem.checkOpUsageStats(this@AutoFreezeService)) {
                    checkForegroundActivity(externalKill)
                }
            }
            exitMonitorJob = null
        }
    }

    private suspend fun checkForegroundActivity(monitorExternalKill: Boolean) {
        val fg = HSystem.pollForegroundPackage(this) ?: return
        if (fg != lastObservedForegroundPkg) {
            lastObservedForegroundPkg = fg
            if (monitorExternalKill && fg != BuildConfig.APPLICATION_ID) {
                AppManager.triggerKillOnLaunch(fg)
            }
        }
        if (HailData.autoFreezeOnExit && trackedLaunchedApps.isNotEmpty()) {
            checkTrackedExitedApps(fg)
        }
    }

    private suspend fun checkTrackedExitedApps(fg: String) {
        if (HailData.isAutoFreezePaused) return
        if (HailData.skipWhileCharging && HSystem.isCharging(this)) return
        val now = SystemClock.elapsedRealtime()
        val exitDelayMs = HailData.autoFreezeExitDelaySeconds * 1000L
        val notifyingPkgs by lazy(LazyThreadSafetyMode.NONE) {
            if (HailData.skipNotifyingApp) getActiveNotificationPackages() else emptySet()
        }
        val mediaPkgs by lazy(LazyThreadSafetyMode.NONE) {
            if (HailData.skipPlayingMedia) HSystem.getPlayingMediaPackages(this) else emptySet()
        }

        var frozeAny = false
        for ((pkg, launchedAt) in trackedLaunchedApps.entries.toList()) {
            val info = HailData.getAppInfo(pkg)
            if (info == null || info.whitelisted || AppManager.isAppFrozen(pkg)) {
                trackedLaunchedApps.remove(pkg)
                leftSinceMap.remove(pkg)
                trackedDependencies.remove(pkg)
                continue
            }
            if (now - launchedAt < LAUNCH_GRACE_MS || fg == pkg) {
                leftSinceMap.remove(pkg)
                continue
            }
            val leftAt = leftSinceMap.getOrPut(pkg) { now }
            if (now - leftAt < exitDelayMs) continue
            if (pkg in notifyingPkgs || pkg in mediaPkgs) continue

            if (AppManager.setAppFrozen(pkg, true)) {
                frozeAny = true
                trackedLaunchedApps.remove(pkg)
                leftSinceMap.remove(pkg)
                val deps = trackedDependencies.remove(pkg).orEmpty()
                freezeUnusedDependencies(deps, fg, notifyingPkgs, mediaPkgs)
            }
        }
        if (frozeAny) {
            withContext(Dispatchers.Main) {
                app.setAutoFreezeService()
            }
        }
    }

    private fun freezeUnusedDependencies(
        deps: List<String>,
        foregroundPkg: String,
        notifyingPkgs: Set<String>,
        mediaPkgs: Set<String>
    ) {
        deps.forEach { dep ->
            val depInfo = HailData.getAppInfo(dep)
            if (depInfo?.whitelisted == true || dep == foregroundPkg || trackedLaunchedApps.containsKey(dep)) return@forEach
            if (dep in notifyingPkgs || dep in mediaPkgs || AppManager.isAppFrozen(dep)) return@forEach
            val neededByTracked = trackedDependencies.values.any { dep in it } ||
                trackedLaunchedApps.keys.any { other -> dep in AppManager.getSupportingPackages(other) }
            val neededByForeground = dep in AppManager.getSupportingPackages(foregroundPkg)
            if (!neededByTracked && !neededByForeground) {
                AppManager.setAppFrozen(dep, true)
            }
        }
    }

    private fun handleNewlyInstalledPackage(pkg: String) {
        val mode = HailData.autoFreezeNewApps
        if (mode == HailData.NEW_APP_NONE || pkg == BuildConfig.APPLICATION_ID) return
        val dhizukuPkg = runCatching { Dhizuku.getOwnerPackageName() }.getOrNull()
        if (pkg == dhizukuPkg || HailData.isChecked(pkg)) return
        val info = HPackages.getApplicationInfoOrNull(pkg) ?: return

        if (mode == HailData.NEW_APP_AUTO) {
            addAndFreezePackage(pkg)
            return
        }
        val label = info.loadLabel(packageManager)
        val contentIntent = HailApi.getIntentForPackage(HailApi.ACTION_ADD_AND_FREEZE, pkg)
            .setClass(this, ApiActivity::class.java)
        val contentPi = PendingIntent.getActivity(
            applicationContext,
            newAppNotificationId(pkg) + 10000,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val addIntent = Intent(this, AutoFreezeService::class.java)
            .setAction(ACTION_SERVICE_ADD_FREEZE)
            .putExtra(HailData.KEY_PACKAGE, pkg)
        val actionPi = PendingIntent.getService(
            applicationContext,
            newAppNotificationId(pkg),
            addIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, newAppChannelID)
            .setSmallIcon(R.drawable.ic_round_frozen)
            .setContentTitle(getString(R.string.new_app_installed_title, label))
            .setContentText(getString(R.string.new_app_installed_text))
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .addAction(R.drawable.ic_round_frozen, getString(R.string.action_add_and_freeze), actionPi)
            .build()
        if (!HTarget.T || ContextCompat.checkSelfPermission(this, POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(this).notify(newAppNotificationId(pkg), notification)
        }
    }

    private fun addAndFreezePackage(pkg: String) {
        if (HPackages.getApplicationInfoOrNull(pkg) == null) return
        HailData.addCheckedApp(pkg, HailData.defaultTagId)
        val froze = AppManager.setAppFrozen(pkg, true)
        if (froze) {
            val label = HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(packageManager) ?: pkg
            serviceScope.launch(Dispatchers.Main) {
                HUI.showToast(R.string.msg_freeze, label)
            }
        }
        app.setAutoFreezeService()
    }

    override fun onDestroy() {
        exitMonitorJob?.cancel()
        serviceScope.cancel()
        if (registeredScreenOff || registeredScreenOn) {
            runCatching { unregisterReceiver(lockReceiver) }
            registeredScreenOff = false
            registeredScreenOn = false
        }
        if (registeredPackageAdded || registeredPackageRemoved) {
            runCatching { unregisterReceiver(packageEventsReceiver) }
            registeredPackageAdded = false
            registeredPackageRemoved = false
        }
        instanceOrNull = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val REQ_FREEZE_AUTO = 100
        private const val REQ_FREEZE_NON_WHITELISTED = 101
        private const val REQ_PAUSE_RESUME = 102
        private const val EXIT_POLL_INTERVAL_MS = 4000L
        private const val KILL_POLL_INTERVAL_MS = 2000L
        private const val NO_USAGE_STATS_POLL_INTERVAL_MS = 15000L
        private const val LAUNCH_GRACE_MS = 3000L
        private const val ACTION_SERVICE_PAUSE = "${BuildConfig.APPLICATION_ID}.service.PAUSE_AUTO_FREEZE"
        private const val ACTION_SERVICE_RESUME = "${BuildConfig.APPLICATION_ID}.service.RESUME_AUTO_FREEZE"
        private const val ACTION_SERVICE_ADD_FREEZE = "${BuildConfig.APPLICATION_ID}.service.ADD_AND_FREEZE"

        @Volatile
        var instanceOrNull: AutoFreezeService? = null
            private set

        val instance: AutoFreezeService get() = instanceOrNull!!

        private val trackedLaunchedApps = ConcurrentHashMap<String, Long>()
        private val leftSinceMap = ConcurrentHashMap<String, Long>()
        private val trackedDependencies = ConcurrentHashMap<String, List<String>>()

        fun trackLaunchedApp(packageName: String, supportingPackages: List<String> = emptyList()) {
            if (!HailData.autoFreezeOnExit || packageName == BuildConfig.APPLICATION_ID) return
            val info = HailData.getAppInfo(packageName) ?: return
            if (info.whitelisted) return
            trackedLaunchedApps[packageName] = SystemClock.elapsedRealtime()
            leftSinceMap.remove(packageName)
            if (supportingPackages.isNotEmpty()) {
                val existing = trackedDependencies[packageName].orEmpty()
                trackedDependencies[packageName] = (existing + supportingPackages).distinct()
            }
            instanceOrNull?.ensureExitMonitorState()
        }

        fun clearTrackedApps() {
            trackedLaunchedApps.clear()
            leftSinceMap.clear()
            trackedDependencies.clear()
        }

        fun getActiveNotificationPackages(): Set<String> = runCatching {
            instanceOrNull?.activeNotifications?.mapTo(mutableSetOf()) { it.packageName } ?: emptySet()
        }.getOrDefault(emptySet())

        fun cancelNewAppNotification(context: Context, pkg: String) {
            NotificationManagerCompat.from(context).cancel(newAppNotificationId(pkg))
        }

        private fun newAppNotificationId(pkg: String): Int = 1000 + (pkg.hashCode() and 0x7FFF)
    }
}