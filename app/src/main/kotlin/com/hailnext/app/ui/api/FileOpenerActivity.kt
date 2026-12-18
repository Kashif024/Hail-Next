package com.hailnext.app.ui.api

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.hailnext.app.BuildConfig
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Proxy Activity that receives external file VIEW/EDIT intents, lets the user pick
 * (or auto-select via saved MIME rule) a frozen app, unfreezes it with supporting apps,
 * and forwards the file URI safely.
 */
class FileOpenerActivity : ComponentActivity() {
    private data class FileRequest(
        val action: String,
        val uri: Uri,
        val mimeType: String?,
        val displayName: String?
    )

    private data class TargetAppItem(
        val packageName: String,
        val label: String,
        val appInfo: ApplicationInfo,
        val activityName: String?,
        val isInHail: Boolean,
        val isFrozen: Boolean,
        val matchesFile: Boolean
    )

    private data class CandidateSet(
        val matching: List<TargetAppItem>,
        val otherHail: List<TargetAppItem>
    )

    private var fileRequest by mutableStateOf<FileRequest?>(null)
    private var busyLabel by mutableStateOf<String?>(null)
    private var showPicker by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        val request = extractFileRequest(intent)
        if (request == null) {
            HUI.showToast(R.string.file_opener_invalid_uri)
            finish()
            return
        }
        fileRequest = request

        val savedPackage = HailData.getFileOpenerPackage(request.mimeType)
            ?.takeIf { it != packageName && HPackages.getApplicationInfoOrNull(it) != null }
        val savedLabel = savedPackage?.let {
            HPackages.getApplicationInfoOrNull(it)?.loadLabel(packageManager)?.toString() ?: it
        }

        if (savedPackage != null && savedLabel != null) {
            busyLabel = savedLabel
            lifecycleScope.launch {
                val launched = launchWithPackage(savedPackage, savedLabel, null, request, saveRule = false)
                if (!launched && !isFinishing) {
                    busyLabel = null
                    showPicker = true
                }
            }
        } else {
            showPicker = true
        }

        setContent {
            AppTheme {
                FileOpenerOverlay()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun FileOpenerOverlay() {
        val request = fileRequest ?: return
        val busy = busyLabel

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            if (busy != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.file_opener_opening, busy),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }

        if (showPicker && busy == null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            var candidates by remember { mutableStateOf<CandidateSet?>(null) }
            var query by remember { mutableStateOf("") }
            var rememberRule by remember { mutableStateOf(false) }
            var showAllHail by remember { mutableStateOf(false) }

            LaunchedEffect(request) {
                val loaded = withContext(Dispatchers.IO) { loadCandidates(request) }
                candidates = loaded
                // Auto-expand all Hail apps when system resolver omitted hidden Hail apps.
                if (loaded.matching.none { it.isInHail } && loaded.otherHail.isNotEmpty()) {
                    showAllHail = true
                }
            }

            ModalBottomSheet(
                onDismissRequest = ::finish,
                sheetState = sheetState
            ) {
                FilePickerSheetContent(
                    request = request,
                    candidates = candidates,
                    query = query,
                    onQueryChange = { query = it },
                    rememberRule = rememberRule,
                    onRememberRuleChange = { rememberRule = it },
                    showAllHail = showAllHail,
                    onToggleShowAllHail = { showAllHail = !showAllHail },
                    onSelectApp = { item ->
                        busyLabel = item.label
                        lifecycleScope.launch {
                            val launched = launchWithPackage(
                                item.packageName,
                                item.label,
                                item.activityName,
                                request,
                                saveRule = rememberRule
                            )
                            if (!launched && !isFinishing) {
                                busyLabel = null
                            }
                        }
                    }
                )
            }
        }
    }

    @Composable
    private fun FilePickerSheetContent(
        request: FileRequest,
        candidates: CandidateSet?,
        query: String,
        onQueryChange: (String) -> Unit,
        rememberRule: Boolean,
        onRememberRuleChange: (Boolean) -> Unit,
        showAllHail: Boolean,
        onToggleShowAllHail: () -> Unit,
        onSelectApp: (TargetAppItem) -> Unit
    ) {
        val grayscaleMatrix = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.displayName ?: stringResource(R.string.file_opener_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!request.mimeType.isNullOrBlank()) {
                        Text(
                            text = request.mimeType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!request.mimeType.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRememberRuleChange(!rememberRule) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = rememberRule,
                        onCheckedChange = onRememberRuleChange
                    )
                    Text(
                        text = stringResource(R.string.file_opener_remember_rule, request.mimeType),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text(stringResource(R.string.hint_search_apps)) },
                leadingIcon = { Icon(imageVector = Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            val loaded = candidates
            if (loaded == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            val q = query.trim()
            val filterFn: (TargetAppItem) -> Boolean = { item ->
                q.isEmpty() ||
                    FuzzySearch.search(item.label, q) ||
                    FuzzySearch.search(item.packageName, q) ||
                    PinyinSearch.searchPinyinAll(item.label, q)
            }
            val matchingFiltered = remember(loaded, q) { loaded.matching.filter(filterFn) }
            val otherHailFiltered = remember(loaded, q) { loaded.otherHail.filter(filterFn) }
            val showOtherHailSection = q.isNotEmpty() || showAllHail

            if (loaded.otherHail.isNotEmpty() && q.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = showAllHail,
                        onClick = onToggleShowAllHail,
                        label = { Text(stringResource(R.string.file_opener_show_all_apps)) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                if (matchingFiltered.isNotEmpty()) {
                    item(key = "header_matching") {
                        SectionHeader(stringResource(R.string.file_opener_matching_section))
                    }
                    items(matchingFiltered, key = { "match_${it.packageName}" }) { item ->
                        TargetAppRow(item, grayscaleMatrix) { onSelectApp(item) }
                    }
                }
                if (showOtherHailSection && otherHailFiltered.isNotEmpty()) {
                    item(key = "header_other_hail") {
                        SectionHeader(stringResource(R.string.file_opener_all_hail_section))
                    }
                    items(otherHailFiltered, key = { "hail_${it.packageName}" }) { item ->
                        TargetAppRow(item, grayscaleMatrix) { onSelectApp(item) }
                    }
                }
                if (matchingFiltered.isEmpty() && (!showOtherHailSection || otherHailFiltered.isEmpty())) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.msg_no_matching_apps),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SectionHeader(title: String) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        )
    }

    @Composable
    private fun TargetAppRow(
        item: TargetAppItem,
        grayscaleMatrix: ColorFilter,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        val iconSize = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }
        val bitmap by produceState<Bitmap?>(null, item.packageName) {
            value = withContext(Dispatchers.IO) {
                AppIconCache.getOrLoadBitmap(context, item.appInfo, HPackages.myUserId, iconSize)
            }
        }
        ListItem(
            headlineContent = {
                Text(text = item.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = {
                Text(text = item.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingContent = {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(40.dp)
                            .alpha(if (item.isFrozen) HailData.frozenIconAlpha else 1f),
                        colorFilter = if (item.isFrozen && HailData.grayscaleIcon) grayscaleMatrix else null
                    )
                }
            },
            trailingContent = {
                if (item.isInHail) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (item.isFrozen) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = stringResource(if (item.isFrozen) R.string.label_frozen else R.string.label_active),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            },
            modifier = Modifier.clickable(onClick = onClick)
        )
    }

    private fun extractFileRequest(incoming: Intent?): FileRequest? {
        if (incoming == null) return null
        val uri = incoming.data ?: incoming.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return null
        if (uri.authority?.startsWith(BuildConfig.APPLICATION_ID) == true) return null
        val displayName = resolveDisplayName(uri)
        val rawMime = HailData.normalizeMimeType(incoming.resolveType(this))
            ?: HailData.normalizeMimeType(runCatching { contentResolver.getType(uri) }.getOrNull())
        val mime = if (rawMime == null || rawMime == "application/octet-stream") {
            inferMimeFromName(displayName ?: uri.lastPathSegment) ?: rawMime
        } else {
            rawMime
        }
        val action = incoming.action?.takeIf { it == Intent.ACTION_VIEW || it == Intent.ACTION_EDIT }
            ?: Intent.ACTION_VIEW
        return FileRequest(action, uri, mime, displayName)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)?.trim()
                            if (!name.isNullOrEmpty()) return name
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment?.let { Uri.decode(it) }?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun inferMimeFromName(name: String?): String? {
        val ext = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() && it != name }
            ?: return null
        return HailData.normalizeMimeType(MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext))
    }

    @SuppressLint("InlinedApi")
    @Suppress("DEPRECATION")
    private fun loadCandidates(request: FileRequest): CandidateSet {
        val checkedMap = HailData.checkedList.associateBy { it.packageName }
        val flags = PackageManager.MATCH_DEFAULT_ONLY or
            if (HTarget.N) {
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
            } else {
                PackageManager.GET_DISABLED_COMPONENTS or PackageManager.GET_UNINSTALLED_PACKAGES
            }
        val probe = Intent(request.action).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            if (!request.mimeType.isNullOrBlank()) setDataAndType(request.uri, request.mimeType)
            else data = request.uri
        }
        val resolveList = queryActivities(probe, flags)
        val seen = linkedMapOf<String, TargetAppItem>()
        resolveList.forEach { info ->
            val actInfo = info.activityInfo ?: return@forEach
            val pkg = actInfo.packageName
            if (pkg == packageName || pkg in seen) return@forEach
            val appInfo = HPackages.getApplicationInfoOrNull(pkg) ?: actInfo.applicationInfo
            val inHail = pkg in checkedMap
            val frozen = AppManager.isAppFrozen(pkg)
            seen[pkg] = TargetAppItem(
                packageName = pkg,
                label = appInfo.loadLabel(packageManager).toString(),
                appInfo = appInfo,
                activityName = actInfo.name,
                isInHail = inHail,
                isFrozen = frozen,
                matchesFile = true
            )
        }
        val matchingSorted = seen.values.sortedWith(
            compareByDescending<TargetAppItem> { it.isInHail && it.isFrozen }
                .thenByDescending { it.isInHail }
                .thenBy(NameComparator) { it.appInfo }
        )
        val otherHailSorted = HailData.checkedList
            .asSequence()
            .filter { it.packageName != packageName && it.packageName !in seen }
            .mapNotNull { info ->
                val appInfo = info.applicationInfo ?: return@mapNotNull null
                TargetAppItem(
                    packageName = info.packageName,
                    label = appInfo.loadLabel(packageManager).toString(),
                    appInfo = appInfo,
                    activityName = null,
                    isInHail = true,
                    isFrozen = AppManager.isAppFrozen(info.packageName),
                    matchesFile = false
                )
            }
            .sortedWith(
                compareByDescending<TargetAppItem> { it.isFrozen }
                    .thenBy(NameComparator) { it.appInfo }
            )
            .toList()
        return CandidateSet(matchingSorted, otherHailSorted)
    }

    private fun queryActivities(intent: Intent, flags: Int) = runCatching {
        if (HTarget.T) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, flags)
        }
    }.getOrDefault(emptyList())

    private suspend fun awaitTargetComponent(
        action: String,
        uri: Uri,
        mimeType: String?,
        targetPackage: String,
        waitForPublish: Boolean
    ): ComponentName? {
        resolveTargetComponent(action, uri, mimeType, targetPackage)?.let { return it }
        if (!waitForPublish) return null
        repeat(7) {
            delay(60)
            resolveTargetComponent(action, uri, mimeType, targetPackage)?.let { return it }
        }
        return null
    }

    private fun resolveTargetComponent(
        action: String,
        uri: Uri,
        mimeType: String?,
        targetPackage: String
    ): ComponentName? {
        val probe = Intent(action).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            setPackage(targetPackage)
            if (!mimeType.isNullOrBlank()) setDataAndType(uri, mimeType) else data = uri
        }
        val match = queryActivities(probe, PackageManager.MATCH_DEFAULT_ONLY).firstOrNull()?.activityInfo
            ?: return null
        return ComponentName(match.packageName, match.name)
    }

    private suspend fun launchWithPackage(
        targetPackage: String,
        targetLabel: String,
        knownActivityName: String?,
        request: FileRequest,
        saveRule: Boolean
    ): Boolean {
        val prep = withContext(Dispatchers.IO) {
            AppManager.prepareForExternalLaunch(targetPackage)
        }
        if (prep.permissionDenied) {
            HUI.showToast(R.string.permission_denied)
            return false
        }
        if (saveRule && !request.mimeType.isNullOrBlank()) {
            HailData.setFileOpenerRule(request.mimeType, targetPackage)
        }
        val component = withContext(Dispatchers.IO) {
            awaitTargetComponent(
                action = request.action,
                uri = request.uri,
                mimeType = request.mimeType,
                targetPackage = targetPackage,
                waitForPublish = prep.changed
            ) ?: knownActivityName?.let { ComponentName(targetPackage, it) }
        }
        val directIntent = buildForwardIntent(
            request = request,
            targetUri = request.uri,
            targetPackage = targetPackage,
            component = component,
            readOnly = false
        )
        if (request.uri.scheme == ContentResolver.SCHEME_CONTENT) {
            val hasRead = (directIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            val hasWrite = (directIntent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
            runCatching {
                when {
                    hasRead && hasWrite -> grantUriPermission(
                        targetPackage,
                        request.uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                    hasWrite -> grantUriPermission(targetPackage, request.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    else -> grantUriPermission(targetPackage, request.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }

        var directFailure = runCatching {
            startActivity(directIntent)
        }.exceptionOrNull()
        if (directFailure == null) {
            finish()
            return true
        }

        // Retry with package-level resolution (with a brief pause if newly unfrozen) if explicit component failed.
        if (directFailure is ActivityNotFoundException) {
            if (prep.changed) delay(120)
            val packageIntent = buildForwardIntent(
                request = request,
                targetUri = request.uri,
                targetPackage = targetPackage,
                component = null,
                readOnly = false
            )
            directFailure = runCatching {
                startActivity(packageIntent)
            }.exceptionOrNull()
            if (directFailure == null) {
                finish()
                return true
            }
        }

        if (directFailure is ActivityNotFoundException && request.uri.scheme == ContentResolver.SCHEME_CONTENT) {
            HUI.showToast(R.string.activity_not_found)
            return false
        }

        // Strict ContentProvider (rejecting re-grant) or file:// exposure: cache readable copy via FileProvider.
        val cachedUri = withContext(Dispatchers.IO) {
            copyToCacheFileUri(request.uri, request.displayName, request.mimeType)
        }
        if (cachedUri != null) {
            val fallbackComponent = withContext(Dispatchers.IO) {
                resolveTargetComponent(request.action, cachedUri, request.mimeType, targetPackage)
            }
            val fallbackIntent = buildForwardIntent(
                request = request,
                targetUri = cachedUri,
                targetPackage = targetPackage,
                component = fallbackComponent,
                readOnly = true
            )
            runCatching {
                grantUriPermission(targetPackage, cachedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val fallbackResult = runCatching {
                startActivity(fallbackIntent)
            }
            if (fallbackResult.isSuccess) {
                finish()
                return true
            }
            HLog.e(fallbackResult.exceptionOrNull() ?: directFailure)
        } else {
            HLog.e(directFailure)
        }
        HUI.showToast(getString(R.string.activity_not_found) + ": $targetLabel")
        return false
    }

    private fun buildForwardIntent(
        request: FileRequest,
        targetUri: Uri,
        targetPackage: String,
        component: ComponentName?,
        readOnly: Boolean
    ): Intent = Intent(request.action).apply {
        if (!request.mimeType.isNullOrBlank()) setDataAndType(targetUri, request.mimeType)
        else data = targetUri
        clipData = if (!readOnly && targetUri == request.uri && intent.clipData != null) {
            intent.clipData
        } else {
            ClipData.newRawUri(request.displayName ?: "", targetUri)
        }
        val incomingGrant = intent.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val effectiveFlags = when {
            readOnly -> Intent.FLAG_GRANT_READ_URI_PERMISSION
            incomingGrant != 0 -> incomingGrant
            else -> Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        addFlags(effectiveFlags)
        if (component != null) {
            setComponent(component)
        } else {
            setPackage(targetPackage)
        }
    }

    private suspend fun copyToCacheFileUri(uri: Uri, displayName: String?, mimeType: String?): Uri? =
        runCatching {
            val dir = File(cacheDir, "file_opener").apply { mkdirs() }
            pruneStaleCacheFiles(dir)
            val targetName = buildSafeCacheName(displayName, mimeType)
            val outFile = File(dir, targetName)
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    HFiles.copy(input, output)
                }
            } ?: return null
            FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile)
        }.onFailure { HLog.e(it) }.getOrNull()

    private fun pruneStaleCacheFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }

    private fun buildSafeCacheName(displayName: String?, mimeType: String?): String {
        val rawBase = displayName?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.take(80)
            ?.takeIf { it.isNotBlank() && it != "." && it != ".." }
            ?: "document"
        val extFromMime = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val finalName = if ('.' in rawBase || extFromMime.isNullOrBlank()) rawBase else "$rawBase.$extFromMime"
        return "${System.currentTimeMillis()}_$finalName"
    }
}
