package com.hailnext.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hailnext.app.BuildConfig
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import kotlinx.coroutines.delay

/**
 * Runs configured Kill-on-boot cleanup after device unlock, waiting briefly for Shizuku/Dhizuku
 * to become ready and re-checking late boot receivers.
 */
class BootKillWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (HailData.killMethod == HailData.KILL_METHOD_NONE) return Result.success()
        val targets = HailData.getKillOnBootPackages().filter {
            it.isNotEmpty() && it != BuildConfig.APPLICATION_ID
        }
        if (targets.isEmpty()) return Result.success()

        repeat(MAX_WAIT_ATTEMPTS) {
            if (AppManager.canKillApps()) {
                delay(INITIAL_SETTLE_MS)
                targets.forEach { AppManager.killApp(it) }
                delay(FOLLOW_UP_DELAY_MS)
                targets.forEach { AppManager.killApp(it) }
                return Result.success()
            }
            delay(WAIT_INTERVAL_MS)
        }
        return Result.failure()
    }

    companion object {
        private const val MAX_WAIT_ATTEMPTS = 10
        private const val WAIT_INTERVAL_MS = 2000L
        private const val INITIAL_SETTLE_MS = 1500L
        private const val FOLLOW_UP_DELAY_MS = 5000L
    }
}
