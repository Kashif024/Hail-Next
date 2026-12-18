package com.hailnext.app.ui.api

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import com.hailnext.app.utils.AppShortcutCatalog.DiscoveredSubShortcut
import com.hailnext.app.utils.AppShortcutCatalog.ShortcutCreatorEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Nova-style internal shortcut picker allowing users to add app sub-shortcuts
 * and external ACTION_CREATE_SHORTCUT items directly into a Hail Next Home tab.
 */
class AddShortcutActivity : ComponentActivity() {
    private var targetTagId: Int = HailData.activeTagId
    private var scopedPackage: String? = null
    private var pendingCreatorPackage: String? = null
    private var stateTick by mutableIntStateOf(0)

    private val createShortcutLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val creatorPkg = pendingCreatorPackage
            pendingCreatorPackage = null
            if (result.resultCode != RESULT_OK || result.data == null) return@registerForActivityResult
            val parsed = AppShortcutCatalog.extractShortcutFromResult(this, creatorPkg, result.data)
            if (parsed == null) {
                HUI.showToast(R.string.shortcut_add_failed)
                return@registerForActivityResult
            }
            val intentUri = parsed.intent.toUri(Intent.URI_INTENT_SCHEME)
            HailData.addShortcut(
                label = parsed.label,
                targetPackage = parsed.targetPackage,
                intentUri = intentUri,
                shortcutId = parsed.shortcutId,
                icon = parsed.icon,
                tagId = targetTagId
            )
            stateTick++
            HUI.showToast(R.string.shortcut_added_msg, parsed.label)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        targetTagId = intent?.takeIf { it.hasExtra(EXTRA_TAG_ID) }
            ?.getIntExtra(EXTRA_TAG_ID, HailData.activeTagId)
            ?: HailData.activeTagId
        if (HailData.tags.none { it.second == targetTagId }) {
            targetTagId = HailData.activeTagId
        }
        scopedPackage = intent?.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() }

        setContent {
            AppTheme {
                AddShortcutScreen()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AddShortcutScreen() {
        val tagName = remember(targetTagId) {
            HailData.tags.find { it.second == targetTagId }?.first ?: getString(R.string.label_default)
        }
        val scopedAppLabel = remember(scopedPackage) {
            scopedPackage?.let { pkg ->
                runCatching {
                    HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(packageManager)?.toString()
                }.getOrNull() ?: pkg
            }
        }

        var selectedTab by remember { mutableIntStateOf(0) }
        var query by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(true) }
        var subShortcuts by remember { mutableStateOf<List<DiscoveredSubShortcut>>(emptyList()) }
        var creators by remember { mutableStateOf<List<ShortcutCreatorEntry>>(emptyList()) }
        val expandedPackages = remember { mutableStateMapOf<String, Boolean>() }

        LaunchedEffect(scopedPackage) {
            loading = true
            val (loadedSubs, loadedCreators) = withContext(Dispatchers.IO) {
                val subs = AppShortcutCatalog.loadSubShortcuts(this@AddShortcutActivity, scopedPackage)
                val ctr = AppShortcutCatalog.loadShortcutCreators(this@AddShortcutActivity, scopedPackage)
                subs to ctr
            }
            subShortcuts = loadedSubs
            creators = loadedCreators
            if (scopedPackage == null && loadedSubs.isEmpty() && loadedCreators.isNotEmpty()) {
                selectedTab = 1
            }
            loading = false
        }

        val addedSubKeys = remember(stateTick, targetTagId) {
            HailData.shortcuts
                .filter { targetTagId in it.tagIdList && !it.shortcutId.isNullOrEmpty() }
                .mapTo(mutableSetOf()) { "${it.targetPackage}:${it.shortcutId}" }
        }

        val trimmedQuery = query.trim()
        val groupedSubs = remember(subShortcuts, trimmedQuery) {
            val matching = if (trimmedQuery.isEmpty()) {
                subShortcuts
            } else {
                subShortcuts.filter { s ->
                    matchesText(trimmedQuery, s.label, s.appLabel, s.packageName)
                }
            }
            matching.groupBy { it.packageName }
                .values
                .sortedBy { group -> group.first().appLabel.lowercase() }
        }

        val filteredCreators = remember(creators, trimmedQuery) {
            if (trimmedQuery.isEmpty()) creators
            else creators.filter { c -> matchesText(trimmedQuery, c.label, c.appLabel, c.packageName) }
        }

        val focusManager = LocalFocusManager.current
        val scheme = MaterialTheme.colorScheme

        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { finish() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = scopedAppLabel ?: stringResource(R.string.title_add_shortcuts),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.adding_to_tag, tagName),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.hint_search_apps),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = null)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (HailData.nineKeySearch) KeyboardType.Phone else KeyboardType.Text,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = scheme.surfaceContainerHigh,
                        unfocusedContainerColor = scheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    )
                )

                if (scopedPackage == null) {
                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text(stringResource(R.string.tab_app_sub_shortcuts)) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text(stringResource(R.string.tab_shortcut_creators)) }
                        )
                    }
                }

                when {
                    loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = stringResource(R.string.shortcut_loading),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    scopedPackage != null -> {
                        val combinedEmpty = groupedSubs.isEmpty() && filteredCreators.isEmpty()
                        if (combinedEmpty) {
                            EmptyShortcutView()
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                groupedSubs.firstOrNull()?.let { list ->
                                    items(list, key = { "sub:${it.stableKey}" }) { sub ->
                                        SubShortcutRow(
                                            sub = sub,
                                            added = sub.stableKey in addedSubKeys,
                                            onClick = { toggleSubShortcut(sub) }
                                        )
                                    }
                                }
                                if (filteredCreators.isNotEmpty()) {
                                    item(key = "creators_header") {
                                        Text(
                                            text = stringResource(R.string.tab_shortcut_creators),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.primary,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                                        )
                                    }
                                    items(filteredCreators, key = { "crt:${it.stableKey}" }) { entry ->
                                        CreatorEntryRow(
                                            entry = entry,
                                            onClick = { launchCreator(entry) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    selectedTab == 0 -> {
                        if (groupedSubs.isEmpty()) {
                            EmptyShortcutView()
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(groupedSubs, key = { it.first().packageName }) { group ->
                                    val pkg = group.first().packageName
                                    val expanded = trimmedQuery.isNotEmpty() || expandedPackages[pkg] == true
                                    AppShortcutGroupCard(
                                        packageName = pkg,
                                        appLabel = group.first().appLabel,
                                        shortcuts = group,
                                        expanded = expanded,
                                        addedSubKeys = addedSubKeys,
                                        onToggleExpand = { expandedPackages[pkg] = !expanded },
                                        onSubClick = { toggleSubShortcut(it) }
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        if (filteredCreators.isEmpty()) {
                            EmptyShortcutView()
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item(key = "hint") {
                                    Text(
                                        text = stringResource(R.string.shortcut_creators_hint),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                                items(filteredCreators, key = { it.stableKey }) { entry ->
                                    CreatorEntryRow(
                                        entry = entry,
                                        onClick = { launchCreator(entry) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AppShortcutGroupCard(
        packageName: String,
        appLabel: String,
        shortcuts: List<DiscoveredSubShortcut>,
        expanded: Boolean,
        addedSubKeys: Set<String>,
        onToggleExpand: () -> Unit,
        onSubClick: (DiscoveredSubShortcut) -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpand)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PackageAppIcon(packageName = packageName, sizeDp = 40)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = appLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pluralStringResource(R.plurals.shortcut_count, shortcuts.size, shortcuts.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant
                    )
                }

                if (expanded) {
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                    shortcuts.forEach { sub ->
                        SubShortcutRow(
                            sub = sub,
                            added = sub.stableKey in addedSubKeys,
                            inGroup = true,
                            onClick = { onSubClick(sub) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SubShortcutRow(
        sub: DiscoveredSubShortcut,
        added: Boolean,
        inGroup: Boolean = false,
        onClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        val content: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val bmp = sub.icon
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = sub.label,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                } else {
                    PackageAppIcon(packageName = sub.packageName, sizeDp = 36)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = sub.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (sub.isDynamic) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = scheme.tertiaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.shortcut_dynamic_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = sub.shortcutId,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (added) scheme.secondaryContainer else scheme.primaryContainer
                ) {
                    Text(
                        text = stringResource(if (added) R.string.label_added_short else R.string.action_add_short),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (added) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        if (inGroup) {
            content()
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerLow,
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
    }

    @Composable
    private fun CreatorEntryRow(
        entry: ShortcutCreatorEntry,
        onClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        val context = LocalContext.current
        val iconPx = with(LocalDensity.current) { 40.dp.roundToPx() }
        val iconBitmap by produceState<Bitmap?>(null, entry.stableKey) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = entry.resolveInfo.loadIcon(context.packageManager)
                    AppShortcutCatalog.drawableToBitmap(drawable, iconPx)
                }.getOrNull()
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap!!.asImageBitmap(),
                        contentDescription = entry.label,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    PackageAppIcon(packageName = entry.packageName, sizeDp = 40)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.appLabel} · ${entry.packageName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Shortcut,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    private fun PackageAppIcon(packageName: String, sizeDp: Int) {
        val context = LocalContext.current
        val iconPx = with(LocalDensity.current) { sizeDp.dp.roundToPx() }
        val synth = HailData.synthesizeAdaptiveIcons
        val bmp by produceState<Bitmap?>(null, packageName, synth) {
            value = withContext(Dispatchers.IO) {
                HPackages.getApplicationInfoOrNull(packageName)?.let { ai ->
                    runCatching { AppIconCache.getOrLoadBitmap(context, ai, HPackages.myUserId, iconPx) }.getOrNull()
                }
            }
        }
        if (bmp != null) {
            Image(
                bitmap = bmp!!.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    private fun EmptyShortcutView() {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Shortcut,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.shortcut_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    private fun toggleSubShortcut(sub: DiscoveredSubShortcut) {
        val existing = HailData.findShortcut(sub.packageName, sub.shortcutId, null)
        if (existing != null && targetTagId in existing.tagIdList) {
            existing.tagIdList.remove(targetTagId)
            if (existing.tagIdList.isEmpty()) {
                HailData.removeShortcut(existing.id)
            } else {
                HailData.saveShortcuts()
            }
            stateTick++
            HUI.showToast(R.string.shortcut_removed_msg, sub.label)
            return
        }

        lifecycleScope.launch {
            val iconBitmap = sub.icon ?: withContext(Dispatchers.IO) {
                HPackages.getApplicationInfoOrNull(sub.packageName)?.let { ai ->
                    runCatching {
                        AppIconCache.getOrLoadBitmap(this@AddShortcutActivity, ai, HPackages.myUserId, 192)
                    }.getOrNull()
                }
            }
            HailData.addShortcut(
                label = sub.label,
                targetPackage = sub.packageName,
                intentUri = sub.intent.toUri(Intent.URI_INTENT_SCHEME),
                shortcutId = sub.shortcutId,
                icon = iconBitmap,
                tagId = targetTagId
            )
            stateTick++
            HUI.showToast(R.string.shortcut_added_msg, sub.label)
        }
    }

    private fun launchCreator(entry: ShortcutCreatorEntry) {
        lifecycleScope.launch {
            if (AppManager.isAppFrozen(entry.packageName)) {
                val unfrozen = withContext(Dispatchers.IO) {
                    AppManager.setAppFrozen(entry.packageName, false)
                }
                if (!unfrozen) {
                    HUI.showToast(R.string.permission_denied)
                    return@launch
                }
            }
            pendingCreatorPackage = entry.packageName
            val intent = Intent(Intent.ACTION_CREATE_SHORTCUT).apply {
                component = ComponentName(entry.packageName, entry.className)
            }
            runCatching {
                createShortcutLauncher.launch(intent)
            }.onFailure {
                pendingCreatorPackage = null
                HUI.showToast(R.string.shortcut_add_failed)
            }
        }
    }

    private fun matchesText(query: String, vararg fields: String): Boolean = fields.any { field ->
        (HailData.nineKeySearch && NineKeySearch.search(query, field, field)) ||
            field.contains(query, ignoreCase = true) ||
            FuzzySearch.search(field, query) ||
            PinyinSearch.searchPinyinAll(field, query)
    }

    companion object {
        private const val EXTRA_TAG_ID = "tag_id"
        private const val EXTRA_PACKAGE_NAME = "package_name"

        fun createIntent(context: Context, tagId: Int = HailData.activeTagId, packageName: String? = null) =
            Intent(context, AddShortcutActivity::class.java).apply {
                putExtra(EXTRA_TAG_ID, tagId)
                if (!packageName.isNullOrBlank()) putExtra(EXTRA_PACKAGE_NAME, packageName)
            }
    }
}
