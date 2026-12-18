package com.hailnext.app.ui.home

import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HailData.tags
import com.hailnext.app.databinding.DialogInputBinding
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.HShortcuts
import com.hailnext.app.utils.HUI
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Shared tag editor & Tag Manager dialogs supporting rename, reorder, add/remove,
 * per-tag freeze method, and hiding/showing individual tags from the Home tab bar.
 */
object TagManager {
    fun showEditTagDialog(
        activity: ComponentActivity,
        layoutInflater: LayoutInflater,
        tagId: Int,
        onApplied: (targetTagId: Int?) -> Unit
    ) {
        val current = tags.find { it.second == tagId } ?: return
        var selectedMethod = HailData.getTagFreezeMethod(tagId)
        var hideFromHome = HailData.isTagHiddenFromHome(tagId)
        var keepFrozen = HailData.isTagKeepFrozen(tagId)
        val canHide = HailData.canHideTagFromHome(tagId)

        openTagInputView(
            activity = activity,
            layoutInflater = layoutInflater,
            titleRes = R.string.action_tag_set,
            initialName = current.first,
            initialMethod = selectedMethod,
            showMethodSelector = true,
            onMethodChanged = { selectedMethod = it },
            showHideToggle = true,
            initialHidden = hideFromHome,
            canToggleHide = canHide,
            onHiddenChanged = { hideFromHome = it },
            showKeepFrozenToggle = true,
            initialKeepFrozen = keepFrozen,
            onKeepFrozenChanged = { keepFrozen = it },
            positiveBlock = { rawName ->
                val trimmed = rawName.trim()
                if (trimmed.isEmpty()) {
                    HUI.showToast(R.string.msg_tag_empty)
                    return@openTagInputView false
                }
                if (tags.any { it.first == trimmed && it.second != tagId }) {
                    HUI.showToast(R.string.msg_tag_exists)
                    return@openTagInputView false
                }
                HailData.renameTag(tagId, trimmed)
                HailData.setTagFreezeMethod(tagId, selectedMethod)
                HailData.setTagKeepFrozen(tagId, keepFrozen, save = false)
                HailData.setTagHiddenFromHome(tagId, hideFromHome, save = true)
                val targetId = if (hideFromHome) HailData.visibleHomeTags.firstOrNull()?.second else tagId
                onApplied(targetId)
                true
            },
            neutralTextRes = if (tagId == 0) R.string.action_manage_tags else R.string.action_tag_remove,
            neutralBlock = {
                if (tagId == 0) {
                    showManageTagsDialog(activity, layoutInflater, tagId, onApplied)
                } else {
                    val prevIdx = (HailData.visibleHomeTags.indexOfFirst { it.second == tagId } - 1).coerceAtLeast(0)
                    HailData.removeTag(tagId)
                    onApplied(HailData.visibleHomeTags.getOrNull(prevIdx)?.second)
                }
            }
        )
    }

    fun showManageTagsDialog(
        activity: ComponentActivity,
        layoutInflater: LayoutInflater,
        currentTagId: Int? = HailData.activeTagId,
        onApplied: (targetTagId: Int?) -> Unit
    ) {
        tags // Ensure loaded before snapshot.
        val workingTags = mutableStateListOf(*tags.toTypedArray())
        val workingMethods = mutableStateMapOf<Int, String?>().apply {
            putAll(HailData.tagFreezeMethods)
        }
        val workingHidden = mutableStateListOf(*HailData.hiddenHomeTagIds.toTypedArray())
        val workingKeepFrozen = mutableStateListOf(*HailData.keepFrozenTagIds.toTypedArray())

        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    ManageTagsContent(
                        activity = activity,
                        workingTags = workingTags,
                        workingMethods = workingMethods,
                        workingHidden = workingHidden,
                        workingKeepFrozen = workingKeepFrozen,
                        onAdd = {
                            openTagInputView(
                                activity = activity,
                                layoutInflater = layoutInflater,
                                titleRes = R.string.action_tag_add,
                                initialName = "",
                                initialMethod = null,
                                showMethodSelector = false,
                                onMethodChanged = {},
                                positiveBlock = { rawName ->
                                    val trimmed = rawName.trim()
                                    if (trimmed.isEmpty()) {
                                        HUI.showToast(R.string.msg_tag_empty)
                                        return@openTagInputView false
                                    }
                                    if (workingTags.any { it.first == trimmed }) {
                                        HUI.showToast(R.string.msg_tag_exists)
                                        return@openTagInputView false
                                    }
                                    val existingIds = workingTags.mapTo(mutableSetOf()) { it.second }
                                    val newId = HailData.generateUniqueTagId(trimmed, existingIds)
                                    workingTags.add(trimmed to newId)
                                    true
                                }
                            )
                        },
                        onEdit = { tagId ->
                            val current = workingTags.find { it.second == tagId } ?: return@ManageTagsContent
                            var chosenMethod = workingMethods[tagId]
                            var hidden = tagId in workingHidden
                            var keepFrozen = tagId in workingKeepFrozen
                            val visibleCount = workingTags.count { it.second !in workingHidden }
                            val canHide = hidden || visibleCount > 1
                            openTagInputView(
                                activity = activity,
                                layoutInflater = layoutInflater,
                                titleRes = R.string.action_tag_set,
                                initialName = current.first,
                                initialMethod = chosenMethod,
                                showMethodSelector = true,
                                onMethodChanged = { chosenMethod = it },
                                showHideToggle = true,
                                initialHidden = hidden,
                                canToggleHide = canHide,
                                onHiddenChanged = { hidden = it },
                                showKeepFrozenToggle = true,
                                initialKeepFrozen = keepFrozen,
                                onKeepFrozenChanged = { keepFrozen = it },
                                positiveBlock = { rawName ->
                                    val trimmed = rawName.trim()
                                    if (trimmed.isEmpty()) {
                                        HUI.showToast(R.string.msg_tag_empty)
                                        return@openTagInputView false
                                    }
                                    if (workingTags.any { it.first == trimmed && it.second != tagId }) {
                                        HUI.showToast(R.string.msg_tag_exists)
                                        return@openTagInputView false
                                    }
                                    val idx = workingTags.indexOfFirst { it.second == tagId }
                                    if (idx >= 0) workingTags[idx] = trimmed to tagId
                                    if (chosenMethod == null) workingMethods.remove(tagId)
                                    else workingMethods[tagId] = chosenMethod
                                    if (hidden && tagId !in workingHidden) workingHidden.add(tagId)
                                    else if (!hidden) workingHidden.remove(tagId)
                                    if (keepFrozen && tagId !in workingKeepFrozen) workingKeepFrozen.add(tagId)
                                    else if (!keepFrozen) workingKeepFrozen.remove(tagId)
                                    true
                                }
                            )
                        }
                    )
                }
            }
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.action_manage_tags)
            .setView(composeView)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newIds = workingTags.mapTo(mutableSetOf()) { it.second }
                val removedIds = tags.map { it.second }.filter { it !in newIds && it != 0 }
                removedIds.forEach { HailData.removeTag(it, save = false) }
                tags.clear()
                tags.addAll(workingTags)
                HailData.tagFreezeMethods.clear()
                workingMethods.forEach { (id, method) ->
                    if (method != null && id in newIds) HailData.tagFreezeMethods[id] = method
                }
                HailData.hiddenHomeTagIds.clear()
                val keptHidden = workingHidden.filterTo(mutableSetOf()) { it in newIds }
                if (keptHidden.size < tags.size) {
                    HailData.hiddenHomeTagIds.addAll(keptHidden)
                }
                HailData.keepFrozenTagIds.clear()
                HailData.keepFrozenTagIds.addAll(workingKeepFrozen.filter { it in newIds })
                HailData.saveApps()
                HailData.saveTags()
                val visible = HailData.visibleHomeTags
                val targetId = currentTagId?.takeIf { id -> visible.any { it.second == id } }
                    ?: visible.firstOrNull()?.second
                targetId?.let { HailData.activeTagId = it }
                onApplied(targetId)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @Composable
    private fun ManageTagsContent(
        activity: ComponentActivity,
        workingTags: MutableList<Pair<String, Int>>,
        workingMethods: MutableMap<Int, String?>,
        workingHidden: MutableList<Int>,
        workingKeepFrozen: MutableList<Int>,
        onAdd: () -> Unit,
        onEdit: (Int) -> Unit
    ) {
        val visibleCount = workingTags.count { it.second !in workingHidden }
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .padding(top = 8.dp)
            ) {
                itemsIndexed(workingTags, key = { _, item -> item.second }) { index, (tagName, tagId) ->
                    val isHidden = tagId in workingHidden
                    val isKeepFrozen = tagId in workingKeepFrozen
                    val appCount = remember(tagId, workingTags.size) {
                        HailData.checkedList.count { tagId in it.tagIdList }
                    }
                    val method = workingMethods[tagId]
                    val subtitle = buildString {
                        append(pluralStringResource(R.plurals.tag_app_count, appCount, appCount))
                        if (isKeepFrozen) {
                            append(" · ")
                            append(stringResource(R.string.action_keep_frozen))
                        }
                        if (isHidden) {
                            append(" · ")
                            append(stringResource(R.string.label_hidden_home))
                        } else if (tagId == 0) {
                            append(" · ")
                            append(stringResource(R.string.action_default_mode))
                        }
                        if (method != null) {
                            append(" · ")
                            append(stringResource(AppManager.actionDisplayRes(method)))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEdit(tagId) }
                            .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = tagName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isHidden) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isKeepFrozen) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = stringResource(R.string.action_keep_frozen),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                if (!isHidden && visibleCount <= 1) {
                                    HUI.showToast(R.string.msg_keep_one_tag_visible)
                                } else if (isHidden) {
                                    workingHidden.remove(tagId)
                                } else {
                                    workingHidden.add(tagId)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(
                                    if (isHidden) R.string.action_show_tag else R.string.action_hide_tag
                                ),
                                tint = if (isHidden) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                if (index > 0) {
                                    val item = workingTags.removeAt(index)
                                    workingTags.add(index - 1, item)
                                }
                            },
                            enabled = index > 0
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.action_move_up)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (index < workingTags.lastIndex) {
                                    val item = workingTags.removeAt(index)
                                    workingTags.add(index + 1, item)
                                }
                            },
                            enabled = index < workingTags.lastIndex
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.action_move_down)
                            )
                        }
                        var menuExpanded by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = null
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_rename)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit(tagId)
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (isKeepFrozen) R.string.action_remove_keep_frozen
                                                else R.string.action_keep_frozen
                                            )
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Shield,
                                            contentDescription = null,
                                            tint = if (isKeepFrozen) MaterialTheme.colorScheme.primary
                                            else LocalContentColor.current
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        if (isKeepFrozen) workingKeepFrozen.remove(tagId)
                                        else workingKeepFrozen.add(tagId)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_add_pin_shortcut)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Shortcut,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        HShortcuts.showAddTagToHomeDialog(activity, tagId)
                                    }
                                )
                                if (tagId != 0) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_tag_remove)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            workingTags.removeAt(index)
                                            workingMethods.remove(tagId)
                                            workingHidden.remove(tagId)
                                            workingKeepFrozen.remove(tagId)
                                            if (workingTags.none { it.second !in workingHidden }) {
                                                workingTags.firstOrNull()?.second?.let { workingHidden.remove(it) }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = onAdd,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Icon(imageVector = Icons.Outlined.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_tag_add))
            }
        }
    }

    @Composable
    private fun TagSwitchRow(
        title: String,
        subtitle: String?,
        checked: Boolean,
        enabled: Boolean = true,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onCheckedChange(!checked) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange
            )
        }
    }

    private fun openTagInputView(
        activity: ComponentActivity,
        layoutInflater: LayoutInflater,
        titleRes: Int,
        initialName: String,
        initialMethod: String?,
        showMethodSelector: Boolean,
        onMethodChanged: (String?) -> Unit,
        showHideToggle: Boolean = false,
        initialHidden: Boolean = false,
        canToggleHide: Boolean = true,
        onHiddenChanged: (Boolean) -> Unit = {},
        showKeepFrozenToggle: Boolean = false,
        initialKeepFrozen: Boolean = false,
        onKeepFrozenChanged: (Boolean) -> Unit = {},
        positiveBlock: (String) -> Boolean,
        neutralTextRes: Int? = null,
        neutralBlock: (() -> Unit)? = null
    ) {
        val inputBinding = DialogInputBinding.inflate(layoutInflater)
        inputBinding.inputLayout.setHint(R.string.tag)
        inputBinding.editText.setText(initialName)
        inputBinding.editText.setSelection(initialName.length)

        val supported = AppManager.supportedActions()
        val showComposeExtras = showHideToggle || showKeepFrozenToggle || (showMethodSelector && supported.size > 1)
        val view: View = if (showComposeExtras) {
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(inputBinding.root)
                addView(ComposeView(activity).apply {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                    setContent {
                        AppTheme {
                            var method by remember { mutableStateOf(initialMethod) }
                            var hidden by remember { mutableStateOf(initialHidden) }
                            var keepFrozen by remember { mutableStateOf(initialKeepFrozen) }
                            val options = remember(supported) { listOf<String?>(null) + supported }
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                                if (showHideToggle) {
                                    TagSwitchRow(
                                        title = stringResource(R.string.hide_from_home),
                                        subtitle = if (canToggleHide) null else stringResource(R.string.msg_keep_one_tag_visible),
                                        checked = hidden,
                                        enabled = canToggleHide,
                                        onCheckedChange = {
                                            hidden = it
                                            onHiddenChanged(it)
                                        }
                                    )
                                }
                                if (showKeepFrozenToggle) {
                                    TagSwitchRow(
                                        title = stringResource(R.string.action_keep_frozen),
                                        subtitle = stringResource(R.string.keep_tag_frozen_summary),
                                        checked = keepFrozen,
                                        onCheckedChange = {
                                            keepFrozen = it
                                            onKeepFrozenChanged(it)
                                        }
                                    )
                                }
                                if (showMethodSelector && supported.size > 1) {
                                    Text(
                                        text = stringResource(R.string.freeze_method),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                    )
                                    options.forEach { opt ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                method = opt
                                                onMethodChanged(opt)
                                            }.padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = method == opt, onClick = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(AppManager.actionDisplayRes(opt)),
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                })
            }
        } else inputBinding.root

        MaterialAlertDialogBuilder(activity)
            .setTitle(titleRes)
            .setView(view)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                positiveBlock(inputBinding.editText.text.toString())
            }
            .apply {
                if (neutralTextRes != null && neutralBlock != null) {
                    setNeutralButton(neutralTextRes) { _, _ -> neutralBlock() }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
