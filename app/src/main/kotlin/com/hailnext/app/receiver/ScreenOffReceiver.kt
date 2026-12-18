package com.hailnext.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hailnext.app.app.HailData
import com.hailnext.app.services.AutoFreezeService
import com.hailnext.app.utils.HSystem
import com.hailnext.app.work.HWork

class ScreenOffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SCREEN_OFF -> {
                HSystem.resetForegroundPollCache()
                AutoFreezeService.instanceOrNull?.onScreenStateChanged(screenOn = false)
                if (HailData.autoFreezeAfterLock) {
                    HWork.setAutoFreeze(true)
                }
            }

            Intent.ACTION_SCREEN_ON -> {
                AutoFreezeService.instanceOrNull?.onScreenStateChanged(screenOn = true)
            }
        }
    }
}