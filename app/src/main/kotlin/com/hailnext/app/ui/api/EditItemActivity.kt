package com.hailnext.app.ui.api

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.lifecycleScope
import com.hailnext.app.R
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Nova-style editor allowing users to rename any Hail Home app or shortcut
 * and replace its icon from Default, Gallery images, Icon Packs, or Installed Apps.
 */
class EditItemActivity : ComponentActivity() {
    private enum class PickerPage { MAIN, ICON_PACK, APP_ICONS }

    private var itemKind: String = KIND_APP
    private var targetKey: String = ""

    private var currentName by mutableStateOf("")
    private var defaultName by mutableStateOf("")
    private var currentIcon by mutableStateOf<Bitmap?>(null)
    private var defaultIcon by mutableStateOf<Bitmap?>(null)
    private var pendingNewBitmap by mutableStateOf<Bitmap?>(null)
    private var resetIconFlag by mutableStateOf(false)
    private var currentPage by mutableStateOf(PickerPage.MAIN)
    private var selectedPack by mutableStateOf<IconPack.IconPackInfo?>(null)

    private val galleryPickerLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri ?: return@registerForActivityResult
            lifecycleScope.launch {
                val decoded = withContext(Dispatchers.IO) { decodeSquareIconFromUri(uri, ICON_TARGET_PX) }
                if (decoded == null) {
                    HUI.showToast(R.string.edit_icon_load_failed)
                    return@launch
                }
                pendingNewBitmap = decoded
                resetIconFlag = false
                currentIcon = decoded
                currentPage = PickerPage.MAIN
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        itemKind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_APP
        targetKey = intent?.getStringExtra(EXTRA_KEY).orEmpty()
        if (targetKey.isEmpty()) {
            finish()
            return
        }

        if (!loadInitialItemState()) {
            HUI.showToast(R.string.app_not_installed)
            finish()
            return
        }

        setContent {
            AppTheme {
                EditItemScreen()
            }
        }
    }

    private fun loadInitialItemState(): Boolean {
        if (itemKind == KIND_SHORTCUT) {
            val sc = HailData.getShortcut(targetKey) ?: return false
            currentName = sc.label
            defaultName = sc.targetPackage.takeIf { it.isNotEmpty() }?.let { pkg ->
                runCatching { HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(packageManager)?.toString() }.getOrNull()
            } ?: sc.label
            val saved = HailData.loadShortcutIconBitmap(sc)
            val fallback = sc.targetPackage.takeIf { it.isNotEmpty() }
                ?.let { HPackages.getApplicationInfoOrNull(it) }
                ?.let { AppIconCache.getOrLoadDefaultBitmap(this, it, ICON_TARGET_PX) }
            defaultIcon = fallback ?: saved
            currentIcon = saved ?: fallback
            return true
        }

        val info = HailData.getAppInfo(targetKey) ?: return false
        currentName = info.name.toString()
        defaultName = info.originalName.toString()
        val ai = info.applicationInfo
        defaultIcon = ai?.let { AppIconCache.getOrLoadDefaultBitmap(this, it, ICON_TARGET_PX) }
        currentIcon = HailData.loadCustomAppIconBitmap(targetKey) ?: defaultIcon
        return true
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun EditItemScreen() {
        BackHandler(enabled = currentPage != PickerPage.MAIN) {
            currentPage = PickerPage.MAIN
        }

        val titleText = when (currentPage) {
            PickerPage.MAIN -> stringResource(R.string.title_edit_item)
            PickerPage.ICON_PACK -> selectedPack?.label ?: stringResource(R.string.icon_pack)
            PickerPage.APP_ICONS -> stringResource(R.string.edit_icon_apps)
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (currentPage != PickerPage.MAIN) {
                                    currentPage = PickerPage.MAIN
                                } else {
                                    finish()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null
                            )
                        }
                    },
                    title = {
                        Text(
                            text = titleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        if (currentPage == PickerPage.MAIN) {
                            IconButton(
                                onClick = {
                                    currentName = defaultName
                                    pendingNewBitmap = null
                                    resetIconFlag = true
                                    currentIcon = defaultIcon
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestartAlt,
                                    contentDescription = stringResource(R.string.action_reset)
                                )
                            }
                            TextButton(onClick = { saveChangesAndFinish() }) {
                                Text(text = stringResource(R.string.action_save))
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentPage) {
                    PickerPage.MAIN -> MainEditorPage()
                    PickerPage.ICON_PACK -> selectedPack?.let { IconPackBrowserPage(it) }
                    PickerPage.APP_ICONS -> AppIconBrowserPage()
                }
            }
        }
    }

    @Composable
    private fun MainEditorPage() {
        val scheme = MaterialTheme.colorScheme
        val focusManager = LocalFocusManager.current
        val iconPacks by produceState<List<IconPack.IconPackInfo>>(emptyList()) {
            value = withContext(Dispatchers.IO) {
                IconPack.getInstalledIconPacks(this@EditItemActivity)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "preview") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.size(104.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val preview = currentIcon
                            if (preview != null) {
                                Image(
                                    bitmap = preview.asImageBitmap(),
                                    contentDescription = currentName,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Android,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.edit_icon_tap_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            item(key = "name_input") {
                OutlinedTextField(
                    value = currentName,
                    onValueChange = { currentName = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text(stringResource(R.string.edit_label_hint)) },
                    trailingIcon = {
                        if (currentName != defaultName) {
                            IconButton(onClick = { currentName = defaultName }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.action_reset)
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() })
                )
            }

            item(key = "icon_section") {
                Text(
                    text = stringResource(R.string.edit_icon_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                )
            }

            item(key = "opt_default") {
                IconSourceCard(
                    icon = Icons.Outlined.Restore,
                    title = stringResource(R.string.edit_icon_default),
                    summary = stringResource(R.string.edit_icon_default_summary),
                    onClick = {
                        pendingNewBitmap = null
                        resetIconFlag = true
                        currentIcon = defaultIcon
                    }
                )
            }

            item(key = "opt_gallery") {
                IconSourceCard(
                    icon = Icons.Outlined.PhotoLibrary,
                    title = stringResource(R.string.edit_icon_gallery),
                    summary = stringResource(R.string.edit_icon_gallery_summary),
                    onClick = { galleryPickerLauncher.launch("image/*") }
                )
            }

            item(key = "opt_apps") {
                IconSourceCard(
                    icon = Icons.Outlined.Apps,
                    title = stringResource(R.string.edit_icon_apps),
                    summary = stringResource(R.string.edit_icon_apps_summary),
                    onClick = { currentPage = PickerPage.APP_ICONS }
                )
            }

            item(key = "packs_header") {
                Text(
                    text = stringResource(R.string.edit_icon_packs_header),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }

            if (iconPacks.isEmpty()) {
                item(key = "packs_empty") {
                    Text(
                        text = stringResource(R.string.edit_icon_packs_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(iconPacks, key = { it.packageName }) { pack ->
                    IconPackEntryCard(
                        pack = pack,
                        onClick = {
                            selectedPack = pack
                            currentPage = PickerPage.ICON_PACK
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun IconSourceCard(
        icon: ImageVector,
        title: String,
        summary: String,
        onClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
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
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    private fun IconPackEntryCard(
        pack: IconPack.IconPackInfo,
        onClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        val iconPx = with(LocalDensity.current) { 36.dp.roundToPx() }
        val packBmp = remember(pack.packageName) {
            pack.icon?.let { AppShortcutCatalog.drawableToBitmap(it, iconPx) }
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
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (packBmp != null) {
                    Image(
                        bitmap = packBmp.asImageBitmap(),
                        contentDescription = pack.label,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pack.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    private fun IconPackBrowserPage(pack: IconPack.IconPackInfo) {
        var search by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(true) }
        var icons by remember { mutableStateOf<List<IconPack.IconPackDrawable>>(emptyList()) }

        LaunchedEffect(pack.packageName) {
            loading = true
            icons = withContext(Dispatchers.IO) {
                IconPack.listPackIcons(this@EditItemActivity, pack.packageName)
            }
            loading = false
        }

        val trimmed = search.trim()
        val filtered = remember(icons, trimmed) {
            if (trimmed.isEmpty()) icons
            else icons.filter { it.resourceName.contains(trimmed, ignoreCase = true) }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            SearchHeaderBar(
                query = search,
                onQueryChange = { search = it },
                placeholder = stringResource(R.string.edit_icon_search)
            )
            when {
                loading -> CenteredLoading()
                filtered.isEmpty() -> CenteredEmpty(stringResource(R.string.msg_no_matching_apps))
                else -> {
                    val context = LocalContext.current
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.resId }) { entry ->
                            val bmp by produceState<Bitmap?>(null, pack.packageName, entry.resId) {
                                value = withContext(Dispatchers.IO) {
                                    IconPack.loadPackDrawableBitmap(context, pack.packageName, entry.resId, ICON_TARGET_PX)
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val chosen = bmp ?: IconPack.loadPackDrawableBitmap(
                                            context,
                                            pack.packageName,
                                            entry.resId,
                                            ICON_TARGET_PX
                                        ) ?: return@clickable
                                        pendingNewBitmap = chosen
                                        resetIconFlag = false
                                        currentIcon = chosen
                                        currentPage = PickerPage.MAIN
                                    }
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.size(52.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp!!.asImageBitmap(),
                                            contentDescription = entry.resourceName,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = entry.resourceName,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AppIconBrowserPage() {
        var search by remember { mutableStateOf("") }
        val apps by produceState<List<Pair<ApplicationInfo, String>>>(emptyList()) {
            value = withContext(Dispatchers.IO) {
                HPackages.getInstalledApplications().map { ai ->
                    val label = runCatching { ai.loadLabel(packageManager).toString() }.getOrDefault(ai.packageName)
                    ai to label
                }.sortedBy { it.second.lowercase() }
            }
        }

        val trimmed = search.trim()
        val filtered = remember(apps, trimmed) {
            if (trimmed.isEmpty()) apps
            else apps.filter { (ai, label) ->
                label.contains(trimmed, ignoreCase = true) ||
                    ai.packageName.contains(trimmed, ignoreCase = true) ||
                    (HailData.nineKeySearch && NineKeySearch.search(trimmed, ai.packageName, label)) ||
                    FuzzySearch.search(label, trimmed) ||
                    PinyinSearch.searchPinyinAll(label, trimmed)
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            SearchHeaderBar(
                query = search,
                onQueryChange = { search = it },
                placeholder = stringResource(R.string.hint_search_apps)
            )
            when {
                apps.isEmpty() -> CenteredLoading()
                filtered.isEmpty() -> CenteredEmpty(stringResource(R.string.msg_no_matching_apps))
                else -> {
                    val context = LocalContext.current
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.first.packageName }) { (ai, label) ->
                            val bmp by produceState<Bitmap?>(null, ai.packageName) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching {
                                        AppIconCache.getOrLoadDefaultBitmap(context, ai, ICON_TARGET_PX)
                                    }.getOrNull()
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val chosen = bmp ?: return@clickable
                                        pendingNewBitmap = chosen
                                        resetIconFlag = false
                                        currentIcon = chosen
                                        currentPage = PickerPage.MAIN
                                    }
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.size(52.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp!!.asImageBitmap(),
                                            contentDescription = label,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                    }
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchHeaderBar(
        query: String,
        onQueryChange: (String) -> Unit,
        placeholder: String
    ) {
        val scheme = MaterialTheme.colorScheme
        val focusManager = LocalFocusManager.current
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text(text = placeholder, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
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
    }

    @Composable
    private fun CenteredLoading() {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }

    @Composable
    private fun CenteredEmpty(message: String) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    private fun saveChangesAndFinish() {
        val trimmed = currentName.trim()
        if (itemKind == KIND_SHORTCUT) {
            HailData.updateShortcutAppearance(
                id = targetKey,
                newLabel = trimmed.ifEmpty { defaultName },
                newIconBitmap = pendingNewBitmap,
                resetIconToDefault = resetIconFlag
            )
        } else {
            HailData.updateAppAppearance(
                packageName = targetKey,
                customLabel = trimmed.ifEmpty { null },
                customIconBitmap = pendingNewBitmap,
                resetIconToDefault = resetIconFlag
            )
        }
        setResult(RESULT_OK)
        finish()
    }

    private fun decodeSquareIconFromUri(uri: Uri, targetPx: Int): Bitmap? = runCatching {
        val raw = if (HTarget.P) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSide = maxOf(info.size.width, info.size.height)
                if (maxSide > targetPx * 2) {
                    decoder.setTargetSampleSize((maxSide / targetPx).coerceAtLeast(1))
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            val sample = if (maxSide > targetPx * 2) (maxSide / targetPx).coerceAtLeast(1) else 1
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } ?: return null

        val side = minOf(raw.width, raw.height).coerceAtLeast(1)
        val left = (raw.width - side) / 2
        val top = (raw.height - side) / 2
        val out = createBitmap(targetPx, targetPx)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(raw, Rect(left, top, left + side, top + side), Rect(0, 0, targetPx, targetPx), paint)
        out
    }.getOrNull()

    companion object {
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_KEY = "key"
        private const val KIND_APP = "app"
        private const val KIND_SHORTCUT = "shortcut"
        private const val ICON_TARGET_PX = 192

        fun intentForApp(context: Context, packageName: String) =
            Intent(context, EditItemActivity::class.java).apply {
                putExtra(EXTRA_KIND, KIND_APP)
                putExtra(EXTRA_KEY, packageName)
            }

        fun intentForShortcut(context: Context, shortcutId: String) =
            Intent(context, EditItemActivity::class.java).apply {
                putExtra(EXTRA_KIND, KIND_SHORTCUT)
                putExtra(EXTRA_KEY, shortcutId)
            }
    }
}
