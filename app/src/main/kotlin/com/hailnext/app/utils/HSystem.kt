package com.hailnext.app.utils

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import com.hailnext.app.app.HailData
import com.hailnext.app.services.AutoFreezeService

object HSystem {
    fun isInteractive(context: Context): Boolean {
        val powerManger = context.getSystemService<PowerManager>()!!
        return powerManger.isInteractive
    }

    fun isCharging(context: Context): Boolean {
        val batteryStatus = IntentFilter(Intent.ACTION_BATTERY_CHANGED).let { filter ->
            context.registerReceiver(null, filter)
        }
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    @Suppress("SameParameterValue")
    private fun checkOp(context: Context, op: String): Boolean {
        val opsManager = context.getSystemService<AppOpsManager>()!!
        val result = if (HTarget.Q) {
            opsManager.unsafeCheckOp(op, android.os.Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            opsManager.checkOp(op, android.os.Process.myUid(), context.packageName)
        }
        return result == AppOpsManager.MODE_ALLOWED
    }

    fun checkOpUsageStats(context: Context): Boolean =
        checkOp(context, AppOpsManager.OPSTR_GET_USAGE_STATS)

    fun isNotificationListenerEnabled(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    @Volatile
    private var lastPollEventTimeMs: Long = 0L

    @Volatile
    private var lastPollForegroundPkg: String? = null

    fun resetForegroundPollCache() {
        lastPollEventTimeMs = 0L
        lastPollForegroundPkg = null
    }

    /** Returns the most recently resumed foreground package using [UsageEvents] with usage-stats fallback. */
    fun getForegroundPackage(context: Context): String? =
        queryForegroundPackage(context, useIncrementalCache = false)

    /**
     * Low-overhead polling variant of [getForegroundPackage] that scans only recent events since the
     * previous poll while still returning the active foreground package when no new launch occurred.
     */
    fun pollForegroundPackage(context: Context): String? =
        queryForegroundPackage(context, useIncrementalCache = true)

    private fun queryForegroundPackage(context: Context, useIncrementalCache: Boolean): String? {
        if (!checkOpUsageStats(context)) return null
        val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return null
        val now = System.currentTimeMillis()

        if (useIncrementalCache) {
            val prevPkg = lastPollForegroundPkg
            val prevTs = lastPollEventTimeMs
            if (prevPkg != null && prevTs in 1..now && (now - prevTs) < POLL_CACHE_MAX_AGE_MS) {
                var latestForeground: String? = null
                var latestEventTs = prevTs
                val ok = runCatching {
                    val events = usageStatsManager.queryEvents((prevTs - POLL_OVERLAP_MS).coerceAtLeast(0L), now)
                    val event = UsageEvents.Event()
                    while (events.hasNextEvent()) {
                        events.getNextEvent(event)
                        if (event.timeStamp > latestEventTs) latestEventTs = event.timeStamp
                        @Suppress("DEPRECATION")
                        if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                            (HTarget.Q && event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
                        ) {
                            latestForeground = event.packageName
                        }
                    }
                }.isSuccess
                if (ok) {
                    if (latestForeground != null) lastPollForegroundPkg = latestForeground
                    lastPollEventTimeMs = latestEventTs.coerceAtLeast(now - POLL_OVERLAP_MS)
                    return lastPollForegroundPkg
                }
            }
        }

        val windowMs = 1000L * 60 * (HailData.autoFreezeDelay + 5)
        var lastForeground: String? = null
        var latestEventTs = 0L
        runCatching {
            val events = usageStatsManager.queryEvents(now - windowMs, now)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.timeStamp > latestEventTs) latestEventTs = event.timeStamp
                @Suppress("DEPRECATION")
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                    (HTarget.Q && event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
                ) {
                    lastForeground = event.packageName
                }
            }
        }
        val resolved = lastForeground ?: usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_BEST,
            now - windowMs,
            now
        )?.maxByOrNull { it.lastTimeUsed }?.packageName
        if (useIncrementalCache && resolved != null) {
            lastPollForegroundPkg = resolved
            lastPollEventTimeMs = latestEventTs.coerceAtLeast(now - POLL_OVERLAP_MS)
        }
        return resolved
    }

    private const val POLL_CACHE_MAX_AGE_MS = 60_000L
    private const val POLL_OVERLAP_MS = 500L

    fun isForegroundApp(context: Context, packageName: String): Boolean =
        getForegroundPackage(context) == packageName

    /** Returns package names currently playing or buffering active media via [MediaSessionManager]. */
    fun getPlayingMediaPackages(context: Context): Set<String> {
        if (!isNotificationListenerEnabled(context)) return emptySet()
        return runCatching {
            val manager = context.getSystemService<MediaSessionManager>() ?: return emptySet()
            val listener = ComponentName(context, AutoFreezeService::class.java)
            manager.getActiveSessions(listener)
                .filter { controller ->
                    when (controller.playbackState?.state) {
                        PlaybackState.STATE_PLAYING,
                        PlaybackState.STATE_BUFFERING,
                        PlaybackState.STATE_CONNECTING -> true

                        else -> false
                    }
                }
                .mapTo(mutableSetOf()) { it.packageName }
        }.getOrDefault(emptySet())
    }

    fun isAppPlayingMedia(context: Context, packageName: String): Boolean =
        packageName in getPlayingMediaPackages(context)
}