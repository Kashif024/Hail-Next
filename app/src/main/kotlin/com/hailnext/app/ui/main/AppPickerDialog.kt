package com.hailnext.app.ui.main

import android.app.Activity
import android.graphics.Bitmap
import android.text.InputType
import android.view.LayoutInflater
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hailnext.app.BuildConfig
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.HailData
import com.hailnext.app.databinding.DialogSupportingAppsBinding
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.FuzzySearch
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.NineKeySearch
import com.hailnext.app.utils.PinyinSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared searchable Compose app-picker helpers used across Home sheets, Apps tab,
 * folder additions, Supporting apps, Kill-on-launch, and Kill-on-boot configuration.
 */
object AppPickerDialog {
    private data class Candidate(
        val appInfo: AppInfo,
        val pkg: String,
        val label: String,
        val inHome: Boolean
    )

    fun bindSearchPickerDialog(
        layoutInflater: LayoutInflater,
        onQueryChange: (String) -> Unit
    ): DialogSupportingAppsBinding = DialogSupportingAppsBinding.inflate(layoutInflater).apply {
        searchInput.apply {
            if (HailData.nineKeySearch) inputType = InputType.TYPE_CLASS_PHONE
            doAfterTextChanged { editable ->
                val txt = editable?.toString() ?: ""
                searchClear.isVisible = txt.isNotEmpty()
                onQueryChange(txt)
            }
        }
        searchClear.setOnClickListener { searchInput.setText("") }
    }

    fun matchesPickerQuery(pkg: String, label: String, query: String): Boolean =
        (HailData.nineKeySearch && NineKeySearch.search(query, pkg, label)) ||
            label.contains(query, ignoreCase = true) ||
            pkg.contains(query, ignoreCase = true) ||
            FuzzySearch.search(pkg, query) ||
            FuzzySearch.search(label, query) ||
            PinyinSearch.searchPinyinAll(label, query)

    @Composable
    fun SearchableAppPickerRow(
        activity: Activity,
        appInfo: AppInfo,
        title: String,
        subtitle: String,
        checked: Boolean?,
        iconSizePx: Int,
        onClick: () -> Unit
    ) {
        val pkg = appInfo.packageName
        val bmp by produceState<Bitmap?>(null, pkg) {
            val ai = appInfo.applicationInfo
            if (ai != null) {
                value = withContext(Dispatchers.IO) {
                    AppIconCache.getOrLoadBitmap(activity, ai, HPackages.myUserId, iconSizePx)
                }
            }
        }
        ListItem(
            headlineContent = {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            supportingContent = {
                Text(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingContent = {
                bmp?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp)
                    )
                }
            },
            trailingContent = checked?.let { isChecked ->
                { Checkbox(checked = isChecked, onCheckedChange = null) }
            },
            modifier = Modifier.clickable(onClick = onClick)
        )
    }

    private fun loadMergedCandidates(
        excludedPackages: Set<String>,
        prioritizedPackages: Set<String>
    ): List<Candidate> {
        val checkedMap = HailData.checkedList.associateBy { it.packageName }
        val installedMap = HPackages.getInstalledApplications().associateBy { it.packageName }
        val merged = buildList {
            checkedMap.values.forEach { add(it) }
            installedMap.keys.forEach { pkg ->
                if (pkg !in checkedMap) add(AppInfo(pkg))
            }
            prioritizedPackages.forEach { pkg ->
                if (pkg !in checkedMap && pkg !in installedMap) add(AppInfo(pkg))
            }
        }
        return merged.asSequence()
            .filter { it.packageName !in excludedPackages }
            .distinctBy { it.packageName }
            .map { candidate ->
                Candidate(
                    appInfo = candidate,
                    pkg = candidate.packageName,
                    label = candidate.name.toString(),
                    inHome = candidate.packageName in checkedMap
                )
            }
            .sortedWith(
                compareByDescending<Candidate> { it.pkg in prioritizedPackages }
                    .thenByDescending { it.inHome }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    private fun filterCandidates(
        allCandidates: List<Candidate>,
        showAllApps: Boolean,
        query: String,
        prioritizedPackages: Set<String>
    ): List<Candidate> {
        val trimmed = query.trim()
        val scopeList = if (showAllApps || trimmed.isNotEmpty() || allCandidates.none { it.inHome }) {
            allCandidates
        } else {
            allCandidates.filter { it.inHome || it.pkg in prioritizedPackages }
        }
        if (trimmed.isEmpty()) return scopeList
        return scopeList.filter { c -> matchesPickerQuery(c.pkg, c.label, trimmed) }
            .sortedWith(
                compareByDescending<Candidate> { it.pkg in prioritizedPackages }
                    .thenByDescending { it.inHome }
                    .thenBy { it.label.lowercase() }
            )
    }

    private fun showMultiPackagePicker(
        activity: Activity,
        layoutInflater: LayoutInflater,
        title: String,
        summaryText: String,
        initialPackages: Collection<String>,
        excludedPackages: Set<String>,
        onConfirmed: (List<String>) -> Unit
    ) {
        val selectedPkgs = mutableStateListOf(*initialPackages.distinct().toTypedArray())
        var queryText by mutableStateOf("")
        val dialogBinding = bindSearchPickerDialog(layoutInflater) { queryText = it }

        dialogBinding.composeContent.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    val initialSet = remember { initialPackages.toSet() }
                    var showAllApps by remember { mutableStateOf(HailData.checkedList.isEmpty()) }
                    val allCandidates by produceState<List<Candidate>>(emptyList()) {
                        value = withContext(Dispatchers.IO) {
                            loadMergedCandidates(excludedPackages, initialSet)
                        }
                    }
                    val filtered = remember(allCandidates, showAllApps, queryText, selectedPkgs.size) {
                        filterCandidates(allCandidates, showAllApps, queryText, selectedPkgs.toSet())
                    }
                    val iconSize = remember { activity.resources.getDimensionPixelSize(R.dimen.app_icon_size) }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !showAllApps,
                                onClick = { showAllApps = false },
                                label = { Text(stringResource(R.string.title_home)) }
                            )
                            FilterChip(
                                selected = showAllApps,
                                onClick = { showAllApps = true },
                                label = { Text(stringResource(R.string.shortcut_all_apps)) }
                            )
                        }
                        if (allCandidates.isNotEmpty() && filtered.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.msg_no_matching_apps),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                            ) {
                                items(filtered, key = { it.pkg }) { candidate ->
                                    val pkg = candidate.pkg
                                    val checked = pkg in selectedPkgs
                                    SearchableAppPickerRow(
                                        activity = activity,
                                        appInfo = candidate.appInfo,
                                        title = candidate.label,
                                        subtitle = pkg,
                                        checked = checked,
                                        iconSizePx = iconSize,
                                        onClick = {
                                            if (checked) selectedPkgs.remove(pkg) else selectedPkgs.add(pkg)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(dialogBinding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                onConfirmed(selectedPkgs.distinct())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun showRelationPicker(
        activity: Activity,
        layoutInflater: LayoutInflater,
        targetInfo: AppInfo,
        title: String,
        summaryText: String,
        targetList: MutableList<String>,
        onSaved: () -> Unit
    ) {
        showMultiPackagePicker(
            activity = activity,
            layoutInflater = layoutInflater,
            title = title,
            summaryText = summaryText,
            initialPackages = targetList,
            excludedPackages = setOf(targetInfo.packageName)
        ) { chosen ->
            targetList.clear()
            targetList.addAll(chosen)
            HailData.saveApps()
            onSaved()
        }
    }

    fun showKillOnLaunchPicker(
        activity: Activity,
        layoutInflater: LayoutInflater,
        triggerPkg: String,
        triggerLabel: String,
        onSaved: () -> Unit
    ) {
        showMultiPackagePicker(
            activity = activity,
            layoutInflater = layoutInflater,
            title = "${activity.getString(R.string.action_kill_on_launch)} · $triggerLabel",
            summaryText = activity.getString(R.string.kill_on_launch_summary),
            initialPackages = HailData.getKillOnLaunchTargets(triggerPkg),
            excludedPackages = setOf(triggerPkg, BuildConfig.APPLICATION_ID)
        ) { chosen ->
            HailData.setKillOnLaunchTargets(triggerPkg, chosen)
            onSaved()
        }
    }

    fun showKillOnBootPicker(
        activity: Activity,
        layoutInflater: LayoutInflater,
        onSaved: () -> Unit
    ) {
        showMultiPackagePicker(
            activity = activity,
            layoutInflater = layoutInflater,
            title = activity.getString(R.string.kill_on_boot_apps),
            summaryText = activity.getString(R.string.kill_on_boot_summary),
            initialPackages = HailData.getKillOnBootPackages(),
            excludedPackages = setOf(BuildConfig.APPLICATION_ID)
        ) { chosen ->
            HailData.setKillOnBootPackages(chosen)
            onSaved()
        }
    }

    fun showSingleAppChooser(
        activity: Activity,
        layoutInflater: LayoutInflater,
        title: String,
        prioritizedPackages: Set<String> = emptySet(),
        onChosen: (packageName: String, label: String) -> Unit
    ) {
        var queryText by mutableStateOf("")
        val dialogBinding = bindSearchPickerDialog(layoutInflater) { queryText = it }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(dialogBinding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialogBinding.composeContent.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    var showAllApps by remember { mutableStateOf(HailData.checkedList.isEmpty()) }
                    val allCandidates by produceState<List<Candidate>>(emptyList()) {
                        value = withContext(Dispatchers.IO) {
                            loadMergedCandidates(setOf(BuildConfig.APPLICATION_ID), prioritizedPackages)
                        }
                    }
                    val filtered = remember(allCandidates, showAllApps, queryText) {
                        filterCandidates(allCandidates, showAllApps, queryText, prioritizedPackages)
                    }
                    val iconSize = remember { activity.resources.getDimensionPixelSize(R.dimen.app_icon_size) }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !showAllApps,
                                onClick = { showAllApps = false },
                                label = { Text(stringResource(R.string.title_home)) }
                            )
                            FilterChip(
                                selected = showAllApps,
                                onClick = { showAllApps = true },
                                label = { Text(stringResource(R.string.shortcut_all_apps)) }
                            )
                        }
                        if (allCandidates.isNotEmpty() && filtered.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.msg_no_matching_apps),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 340.dp)
                            ) {
                                items(filtered, key = { it.pkg }) { candidate ->
                                    SearchableAppPickerRow(
                                        activity = activity,
                                        appInfo = candidate.appInfo,
                                        title = candidate.label,
                                        subtitle = candidate.pkg,
                                        checked = null,
                                        iconSizePx = iconSize,
                                        onClick = {
                                            dialog.dismiss()
                                            onChosen(candidate.pkg, candidate.label)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }
}
