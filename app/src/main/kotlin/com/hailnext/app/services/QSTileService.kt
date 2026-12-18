package com.hailnext.app.services

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailData
import com.hailnext.app.utils.HTarget

@RequiresApi(Build.VERSION_CODES.N)
abstract class BaseQSTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onTileAdded() {
        updateTile()
    }

    protected abstract fun updateTile()

    protected fun launchApiAction(action: String) {
        val intent = Intent(action).setPackage(packageName).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (HTarget.U) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class QSTileService : BaseQSTileService() {
    override fun onClick() {
        super.onClick()
        if (HailData.tileAction == HailData.AUTO_FREEZE_AFTER_LOCK) {
            toggleAutoFreeze(this)
            updateTile()
            return
        }
        launchApiAction(
            when (HailData.tileAction) {
                HailData.ACTION_FREEZE_ALL -> HailApi.ACTION_FREEZE_ALL
                HailData.ACTION_FREEZE_NON_WHITELISTED -> HailApi.ACTION_FREEZE_NON_WHITELISTED
                HailData.ACTION_LOCK -> HailApi.ACTION_LOCK
                HailData.ACTION_LOCK_FREEZE -> HailApi.ACTION_LOCK_FREEZE
                else -> HailApi.ACTION_UNFREEZE_ALL
            }
        )
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(
            this, when (HailData.tileAction) {
                HailData.ACTION_UNFREEZE_ALL -> R.drawable.ic_round_unfrozen
                HailData.ACTION_LOCK, HailData.ACTION_LOCK_FREEZE -> R.drawable.ic_outline_lock
                else -> R.drawable.ic_round_frozen
            }
        )
        tile.label =
            resources.getStringArray(R.array.tile_action_entries)[HailData.TILE_ACTION_VALUES.indexOf(HailData.tileAction)]
        tile.state =
            if (HailData.tileAction != HailData.AUTO_FREEZE_AFTER_LOCK || (HailData.autoFreezeAfterLock && !HailData.isAutoFreezePaused)) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
        tile.updateTile()
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class QSFreezeNonWhitelistedTileService : BaseQSTileService() {
    override fun onClick() {
        super.onClick()
        launchApiAction(HailApi.ACTION_FREEZE_NON_WHITELISTED)
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_round_frozen)
        tile.label = getString(R.string.action_freeze_non_whitelisted)
        tile.state = Tile.STATE_ACTIVE
        tile.updateTile()
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class QSLockFreezeTileService : BaseQSTileService() {
    override fun onClick() {
        super.onClick()
        launchApiAction(HailApi.ACTION_LOCK_FREEZE)
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_outline_lock)
        tile.label = getString(R.string.action_lock_freeze)
        tile.state = Tile.STATE_ACTIVE
        tile.updateTile()
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class QSAutoFreezeToggleTileService : BaseQSTileService() {
    override fun onClick() {
        super.onClick()
        toggleAutoFreeze(this)
        updateTile()
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_round_frozen)
        tile.label = getString(R.string.auto_freeze)
        val active = HailData.autoFreezeAfterLock && !HailData.isAutoFreezePaused
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (HTarget.Q) {
            tile.subtitle = when {
                HailData.isAutoFreezePaused -> getString(R.string.qs_state_paused)
                HailData.autoFreezeAfterLock -> getString(R.string.qs_state_active)
                else -> getString(R.string.qs_state_off)
            }
        }
        tile.updateTile()
    }
}

@RequiresApi(Build.VERSION_CODES.N)
private fun toggleAutoFreeze(context: TileService) {
    if (HailData.isAutoFreezePaused) {
        HailData.resumeAutoFreeze()
    } else {
        HailData.autoFreezeAfterLock = !HailData.autoFreezeAfterLock
        app.setAutoFreezeService(context = context)
    }
}