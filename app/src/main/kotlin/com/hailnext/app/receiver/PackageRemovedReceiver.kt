package com.hailnext.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.app.HailData

/** Removes uninstalled packages from Hail Next when automatic cleanup is enabled. */
class PackageRemovedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (HailData.handlePackageRemovedBroadcast(intent)) {
            app.setAutoFreezeService()
        }
    }
}
