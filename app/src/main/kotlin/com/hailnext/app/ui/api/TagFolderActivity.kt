package com.hailnext.app.ui.api

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HomeShortcut
import com.hailnext.app.ui.home.HomeItem
import com.hailnext.app.ui.main.MainActivity
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Floating translucent folder overlay launched from a pinned Tag Folder shortcut,
 * letting users unfreeze & launch any app in the tag in one tap directly over their launcher.
 */
class TagFolderActivity : ComponentActivity() {
    private var resolvedTagId by mutableIntStateOf(Int.MIN_VALUE)
    private var refreshTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        if (!resolveTagFromIntent(intent)) return
        setContent {
            AppTheme {
                TagFolderOverlay()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (resolveTagFromIntent(intent)) refreshTick++
    }

    override fun onResume() {
        super.onResume()
        refreshTick++
    }

    private fun resolveTagFromIntent(intent: Intent?): Boolean {
        val idExtra = intent?.takeIf { it.hasExtra(HailData.KEY_TAG_ID) }
            ?.getIntExtra(HailData.KEY_TAG_ID, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val nameExtra = intent?.getStringExtra(HailData.KEY_TAG)
        val matched = HailData.tags.find { it.second == idExtra }
            ?: nameExtra?.let { name -> HailData.tags.find { it.first == name } }
        if (matched == null) {
            HUI.showToast(R.string.msg_tag_unavailable)
            finish()
            return false
        }
        resolvedTagId = matched.second
        return true
    }

    @Composable
    private fun TagFolderOverlay() {
        val tagPair = remember(resolvedTagId, refreshTick) {
            HailData.tags.find { it.second == resolvedTagId }
        }
        val tagApps = remember(resolvedTagId, refreshTick) {
            HailData.checkedList.filter {
                resolvedTagId in it.tagIdList && it.applicationInfo != null
            }
        }
        val folderItems = remember(resolvedTagId, refreshTick) {
            val apps = tagApps.map { HomeItem.App(it) }
            val shortcuts = HailData.shortcuts
                .filter { resolvedTagId in it.tagIdList }
                .map { HomeItem.Shortcut(it) }
            (apps + shortcuts).sortedWith(compareBy<HomeItem> { !it.pinned }.thenBy { it.label.toString().lowercase() })
        }
        val frozenCount = remember(tagApps, refreshTick) {
            tagApps.count { AppManager.isAppFrozen(it.packageName) }
        }
        val grayscaleMatrix = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickableNoRipple { finish() },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 48.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .clickableNoRipple {},
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tagPair?.first ?: getString(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${resources.getQuantityString(R.plurals.tag_app_count, folderItems.size, folderItems.size)} · $frozenCount ${getString(R.string.filter_frozen_apps)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            setTagListFrozen(tagApps.filterNot { it.effectiveKeepFrozen }, false)
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.WbSunny,
                                contentDescription = stringResource(R.string.action_unfreeze_tag)
                            )
                        }
                        IconButton(onClick = {
                            setTagListFrozen(tagApps.filterNot { it.whitelisted }, true)
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.AcUnit,
                                contentDescription = stringResource(R.string.action_freeze_tag)
                            )
                        }
                        IconButton(onClick = {
                            startActivity(Intent(this@TagFolderActivity, MainActivity::class.java))
                            finish()
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = stringResource(R.string.app_name)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (folderItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.nothing_here),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(folderItems, key = { it.stableId }) { item ->
                                when (item) {
                                    is HomeItem.App -> FolderAppCell(
                                        info = item.appInfo,
                                        tick = refreshTick,
                                        grayscaleFilter = grayscaleMatrix,
                                        onClick = { launchAndFinish(item.appInfo.packageName) },
                                        onLongClick = { showAppQuickMenu(item.appInfo) }
                                    )

                                    is HomeItem.Shortcut -> FolderShortcutCell(
                                        shortcut = item.shortcut,
                                        tick = refreshTick,
                                        grayscaleFilter = grayscaleMatrix,
                                        onClick = { launchShortcutAndFinish(item.shortcut) },
                                        onLongClick = { showShortcutQuickMenu(item.shortcut) }
                                    )

                                    is HomeItem.Folder -> {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun FolderAppCell(
        info: AppInfo,
        tick: Int,
        grayscaleFilter: ColorFilter,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val context = LocalContext.current
        val iconSize = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }
        val appInfo = info.applicationInfo
        val activeAction = remember(info.packageName, tick) { AppManager.activeFreezeAction(info.packageName) }
        val bitmap by produceState<Bitmap?>(null, info.packageName) {
            if (appInfo != null) {
                value = withContext(Dispatchers.IO) {
                    AppIconCache.getOrLoadBitmap(context, appInfo, HPackages.myUserId, iconSize)
                }
            }
        }
        val label = remember(info.packageName, info.whitelisted) {
            buildString {
                if (info.whitelisted) append("\uD83D\uDD12")
                append(info.name)
            }
        }
        FolderGridCell(
            label = label,
            bitmap = bitmap,
            activeAction = activeAction,
            grayscaleFilter = grayscaleFilter,
            onClick = onClick,
            onLongClick = onLongClick
        )
    }

    @Composable
    private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
        clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )

    @Composable
    private fun FolderShortcutCell(
        shortcut: HomeShortcut,
        tick: Int,
        grayscaleFilter: ColorFilter,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val context = LocalContext.current
        val iconSize = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }
        val activeAction = remember(shortcut.id, shortcut.targetPackage, tick) {
            shortcut.targetPackage.takeIf { it.isNotEmpty() }?.let { AppManager.activeFreezeAction(it) }
        }
        val bitmap by produceState<Bitmap?>(null, shortcut.id, shortcut.iconFileName) {
            value = withContext(Dispatchers.IO) {
                AppIconCache.getOrLoadShortcutBitmap(context, shortcut, iconSize)
            }
        }
        FolderGridCell(
            label = shortcut.label,
            bitmap = bitmap,
            activeAction = activeAction,
            grayscaleFilter = grayscaleFilter,
            onClick = onClick,
            onLongClick = onLongClick
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FolderGridCell(
        label: String,
        bitmap: Bitmap?,
        activeAction: String?,
        grayscaleFilter: ColorFilter,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val frozen = activeAction != null
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.size(48.dp)) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (frozen) HailData.frozenIconAlpha else 1f),
                        colorFilter = if (HailData.grayscaleIcon && frozen) grayscaleFilter else null
                    )
                }
                if (frozen) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(16.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_frozen),
                            contentDescription = null,
                            tint = colorResource(AppManager.freezeBadgeColorRes(activeAction)),
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(if (frozen) HailData.frozenIconAlpha.coerceAtLeast(0.6f) else 1f)
            )
        }
    }

    private fun launchShortcutAndFinish(shortcut: HomeShortcut) {
        val res = AppShortcutCatalog.launchShortcut(this, shortcut)
        if (res.unfrozenChanged) refreshTick++
        when (res.outcome) {
            AppShortcutCatalog.LaunchOutcome.LAUNCHED -> finish()
            AppShortcutCatalog.LaunchOutcome.NOT_INSTALLED -> HUI.showToast(R.string.app_not_installed)
            AppShortcutCatalog.LaunchOutcome.PERMISSION_DENIED -> HUI.showToast(R.string.permission_denied)
            AppShortcutCatalog.LaunchOutcome.FAILED -> HUI.showToast(R.string.activity_not_found)
        }
    }

    private fun showShortcutQuickMenu(shortcut: HomeShortcut) {
        val actions = buildList {
            add(getString(R.string.action_launch) to { launchShortcutAndFinish(shortcut) })
            if (shortcut.targetPackage.isNotEmpty() && HPackages.getApplicationInfoOrNull(shortcut.targetPackage) != null) {
                val frozen = AppManager.isAppFrozen(shortcut.targetPackage)
                add(
                    getString(if (frozen) R.string.action_unfreeze else R.string.action_freeze) to {
                        if (AppManager.setAppFrozen(shortcut.targetPackage, !frozen)) {
                            app.setAutoFreezeService()
                            refreshTick++
                        } else {
                            HUI.showToast(R.string.permission_denied)
                        }
                    }
                )
                add(
                    getString(R.string.action_details) to {
                        HUI.startActivity(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            HPackages.packageUri(shortcut.targetPackage)
                        )
                    }
                )
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(shortcut.label)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun launchAndFinish(pkg: String) {
        val prep = AppManager.prepareForLaunch(pkg)
        if (prep.permissionDenied) {
            HUI.showToast(R.string.permission_denied)
            return
        }
        if (prep.changed) refreshTick++
        prep.launchIntent?.let {
            startActivity(it)
            finish()
        } ?: HUI.showToast(R.string.activity_not_found)
    }

    private fun setTagListFrozen(list: List<AppInfo>, frozen: Boolean) {
        val targets = list.filter { AppManager.isAppFrozen(it.packageName) != frozen }
        if (targets.isEmpty()) return
        when (val result = AppManager.setListFrozen(frozen, *targets.toTypedArray())) {
            null -> HUI.showToast(R.string.permission_denied)
            else -> {
                app.setAutoFreezeService()
                HUI.showToast(if (frozen) R.string.msg_freeze else R.string.msg_unfreeze, result)
                refreshTick++
            }
        }
    }

    private fun showAppQuickMenu(info: AppInfo) {
        val pkg = info.packageName
        val frozen = AppManager.isAppFrozen(pkg)
        val actions = listOf(
            getString(R.string.action_launch) to { launchAndFinish(pkg) },
            getString(if (frozen) R.string.action_unfreeze else R.string.action_freeze) to {
                if (AppManager.setAppFrozen(pkg, !frozen)) {
                    app.setAutoFreezeService()
                    refreshTick++
                } else {
                    HUI.showToast(R.string.permission_denied)
                }
            },
            getString(R.string.action_details) to {
                HUI.startActivity(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, HPackages.packageUri(pkg))
            }
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(info.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
