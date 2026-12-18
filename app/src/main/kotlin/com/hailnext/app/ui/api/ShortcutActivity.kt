package com.hailnext.app.ui.api

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.hailnext.app.R
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Handles `android.intent.action.CREATE_SHORTCUT` from launchers (e.g., Nova Launcher)
 * so users can directly pick an app launch shortcut or Hail action/tag shortcut.
 */
class ShortcutActivity : ComponentActivity() {
    private data class ShortcutActionItem(
        val id: String,
        val label: String,
        val subtitle: String,
        val iconRes: Int,
        val intent: Intent,
        val folderTagId: Int? = null
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        setContent {
            AppTheme {
                ShortcutPickerScreen()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ShortcutPickerScreen() {
        var selectedTab by remember { mutableIntStateOf(0) }
        var query by remember { mutableStateOf("") }
        var showAllApps by remember { mutableStateOf(false) }

        val installedApps by produceState<List<ApplicationInfo>>(emptyList(), showAllApps) {
            value = withContext(Dispatchers.IO) {
                val base = if (showAllApps) {
                    HPackages.getInstalledApplications().filter { it.packageName != packageName }
                } else {
                    HailData.checkedList.mapNotNull { it.applicationInfo }
                }
                base.sortedWith(NameComparator)
            }
        }

        val filteredApps = remember(installedApps, query) {
            if (query.isBlank()) installedApps
            else installedApps.filter { info ->
                val label = info.loadLabel(packageManager).toString()
                FuzzySearch.search(info.packageName, query) ||
                    FuzzySearch.search(label, query) ||
                    PinyinSearch.searchPinyinAll(label, query)
            }
        }

        val actionItems = remember(query) {
            buildActionItems().filter { item ->
                query.isBlank() ||
                    FuzzySearch.search(item.label, query) ||
                    FuzzySearch.search(item.subtitle, query)
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(title = { Text(stringResource(R.string.shortcut_picker_title)) })
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.title_apps)) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(stringResource(R.string.shortcut_tab_actions)) }
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.action_search)) },
                    singleLine = true
                )
                if (selectedTab == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !showAllApps,
                            onClick = { showAllApps = false },
                            label = { Text(stringResource(R.string.title_home)) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        FilterChip(
                            selected = showAllApps,
                            onClick = { showAllApps = true },
                            label = { Text(stringResource(R.string.shortcut_all_apps)) }
                        )
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filteredApps, key = { it.packageName }) { appInfo ->
                            AppShortcutRow(appInfo) {
                                selectAppShortcut(appInfo)
                            }
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(actionItems, key = { it.id }) { action ->
                            ListItem(
                                headlineContent = { Text(action.label) },
                                supportingContent = { Text(action.subtitle) },
                                leadingContent = {
                                    if (action.folderTagId != null) {
                                        val folderBmp by produceState<Bitmap?>(null, action.folderTagId) {
                                            value = withContext(Dispatchers.IO) {
                                                HShortcuts.buildTagFolderBitmap(action.folderTagId)
                                            }
                                        }
                                        folderBmp?.let {
                                            Image(
                                                bitmap = it.asImageBitmap(),
                                                contentDescription = null,
                                                modifier = Modifier.size(40.dp)
                                            )
                                        } ?: Icon(
                                            imageVector = Icons.Outlined.AcUnit,
                                            contentDescription = null
                                        )
                                    } else {
                                        Icon(
                                            imageVector = when (action.iconRes) {
                                                R.drawable.ic_round_unfrozen_shortcut -> Icons.Outlined.WbSunny
                                                R.drawable.ic_outline_lock_shortcut -> Icons.Outlined.Lock
                                                else -> Icons.Outlined.AcUnit
                                            },
                                            contentDescription = null
                                        )
                                    }
                                },
                                modifier = Modifier.clickable {
                                    selectActionShortcut(action)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AppShortcutRow(appInfo: ApplicationInfo, onClick: () -> Unit) {
        val context = LocalContext.current
        val iconSize = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }
        val bitmap by produceState<Bitmap?>(null, appInfo.packageName) {
            value = withContext(Dispatchers.IO) {
                AppIconCache.getOrLoadBitmap(context, appInfo, HPackages.myUserId, iconSize)
            }
        }
        val label = remember(appInfo.packageName) {
            appInfo.loadLabel(packageManager).toString()
        }
        ListItem(
            headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text(appInfo.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingContent = {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                }
            },
            modifier = Modifier.clickable(onClick = onClick)
        )
    }

    private fun buildActionItems(): List<ShortcutActionItem> = buildList {
        add(
            ShortcutActionItem(
                HailApi.ACTION_FREEZE_ALL,
                getString(R.string.action_freeze_all),
                getString(R.string.app_name),
                R.drawable.ic_round_frozen_shortcut,
                Intent(HailApi.ACTION_FREEZE_ALL).setPackage(packageName)
            )
        )
        add(
            ShortcutActionItem(
                HailApi.ACTION_UNFREEZE_ALL,
                getString(R.string.action_unfreeze_all),
                getString(R.string.app_name),
                R.drawable.ic_round_unfrozen_shortcut,
                Intent(HailApi.ACTION_UNFREEZE_ALL).setPackage(packageName)
            )
        )
        add(
            ShortcutActionItem(
                HailApi.ACTION_FREEZE_NON_WHITELISTED,
                getString(R.string.action_freeze_non_whitelisted),
                getString(R.string.app_name),
                R.drawable.ic_round_frozen_shortcut,
                Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED).setPackage(packageName)
            )
        )
        add(
            ShortcutActionItem(
                HailApi.ACTION_LOCK,
                getString(R.string.action_lock),
                getString(R.string.app_name),
                R.drawable.ic_outline_lock_shortcut,
                Intent(HailApi.ACTION_LOCK).setPackage(packageName)
            )
        )
        add(
            ShortcutActionItem(
                HailApi.ACTION_LOCK_FREEZE,
                getString(R.string.action_lock_freeze),
                getString(R.string.app_name),
                R.drawable.ic_outline_lock_shortcut,
                Intent(HailApi.ACTION_LOCK_FREEZE).setPackage(packageName)
            )
        )
        HailData.tags.forEach { (tagName, tagId) ->
            add(
                ShortcutActionItem(
                    "tag_folder_$tagId",
                    "${getString(R.string.action_tag_folder)}: $tagName",
                    tagName,
                    R.drawable.ic_round_unfrozen_shortcut,
                    HailApi.getIntentForTag(HailApi.ACTION_OPEN_TAG_FOLDER, tagName),
                    folderTagId = tagId
                )
            )
            add(
                ShortcutActionItem(
                    "${HailApi.ACTION_FREEZE_TAG}:$tagName",
                    "${getString(R.string.action_freeze_tag)}: $tagName",
                    tagName,
                    R.drawable.ic_round_frozen_shortcut,
                    HailApi.getIntentForTag(HailApi.ACTION_FREEZE_TAG, tagName)
                )
            )
            add(
                ShortcutActionItem(
                    "${HailApi.ACTION_UNFREEZE_TAG}:$tagName",
                    "${getString(R.string.action_unfreeze_tag)}: $tagName",
                    tagName,
                    R.drawable.ic_round_unfrozen_shortcut,
                    HailApi.getIntentForTag(HailApi.ACTION_UNFREEZE_TAG, tagName)
                )
            )
        }
    }

    private fun selectAppShortcut(appInfo: ApplicationInfo) {
        if (!HailData.isChecked(appInfo.packageName)) {
            HailData.addCheckedApp(appInfo.packageName, HailData.activeTagId)
        }
        val shortcut = HShortcuts.buildPackageShortcut(
            appInfo,
            appInfo.packageName,
            appInfo.loadLabel(packageManager),
            HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, appInfo.packageName)
        )
        finishWithShortcut(shortcut)
    }

    private fun selectActionShortcut(item: ShortcutActionItem) {
        val shortcut = if (item.folderTagId != null) {
            HShortcuts.buildTagFolderShortcut(item.folderTagId, item.subtitle)
        } else {
            val drawable = AppCompatResources.getDrawable(this, item.iconRes)!!
            HShortcuts.buildDrawableShortcut(drawable, item.id, item.label, item.intent)
        }
        finishWithShortcut(shortcut)
    }

    private fun finishWithShortcut(shortcut: ShortcutInfoCompat) {
        setResult(RESULT_OK, ShortcutManagerCompat.createShortcutResultIntent(this, shortcut))
        finish()
    }
}
