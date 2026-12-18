package com.hailnext.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hailnext.app.app.HailData
import com.hailnext.app.work.HWork

/**
 * Enqueues [com.hailnext.app.work.BootKillWorker] when the device finishes booting so
 * configured apps are killed via the secondary kill method.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in BOOT_ACTIONS) return
        if (HailData.killMethod != HailData.KILL_METHOD_NONE && HailData.getKillOnBootPackages().isNotEmpty()) {
            HWork.enqueueBootKill()
        }
    }

    companion object {
        private val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
    }
}
