package com.hailnext.app.ui.scanner

import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.FreezeSafetyScanner
import com.hailnext.app.app.FreezeSafetyScanner.SafetyLevel
import com.hailnext.app.app.FreezeSafetyScanner.ScanEntry
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.main.MainFragment
import com.hailnext.app.ui.main.SheetAction
import com.hailnext.app.ui.main.showAppActionSheet
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Scans all installed user and system apps, classifies freeze safety,
 * and lets users tap to freeze/manage or long-press to research on Google.
 */
class ScannerFragment : MainFragment() {

    private enum class SourceFilter { ALL, USER, SYSTEM }
    private enum class StateFilter { ALL, FROZEN, ACTIVE }

    private var allEntries by mutableStateOf<List<ScanEntry>>(emptyList())
    private var scanning by mutableStateOf(false)
    private var grayscalePref by mutableStateOf(HailData.grayscaleIcon)
    private var frozenAlphaPref by mutableFloatStateOf(HailData.frozenIconAlpha)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AppTheme {
                ScannerScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        grayscalePref = HailData.grayscaleIcon
        frozenAlphaPref = HailData.frozenIconAlpha
        if (allEntries.isEmpty() && !scanning) {
            runScan()
        } else if (allEntries.isNotEmpty()) {
            refreshEntryStates()
        }
    }

    @Composable
    private fun ScannerScreen() {
        var query by remember { mutableStateOf("") }
        var safetyFilter by remember { mutableStateOf<SafetyLevel?>(null) }
        var sourceFilter by remember { mutableStateOf(SourceFilter.ALL) }
        var stateFilter by remember { mutableStateOf(StateFilter.ALL) }

        val scopedEntries = remember(allEntries, sourceFilter, stateFilter) {
            allEntries.filter { entry ->
                val matchesSource = when (sourceFilter) {
                    SourceFilter.ALL -> true
                    SourceFilter.USER -> !entry.isSystem
                    SourceFilter.SYSTEM -> entry.isSystem
                }
                val matchesState = when (stateFilter) {
                    StateFilter.ALL -> true
                    StateFilter.FROZEN -> entry.isFrozen
                    StateFilter.ACTIVE -> !entry.isFrozen
                }
                matchesSource && matchesState
            }
        }

        val safeCount = remember(scopedEntries) { scopedEntries.count { it.safety == SafetyLevel.SAFE } }
        val cautionCount = remember(scopedEntries) { scopedEntries.count { it.safety == SafetyLevel.CAUTION } }
        val criticalCount = remember(scopedEntries) { scopedEntries.count { it.safety == SafetyLevel.CRITICAL } }

        val filtered = remember(scopedEntries, safetyFilter, query) {
            val q = query.trim()
            scopedEntries.filter { entry ->
                (safetyFilter == null || entry.safety == safetyFilter) &&
                    (q.isEmpty() || matchesQuery(entry, q))
            }
        }

        val focusManager = LocalFocusManager.current
        val scheme = MaterialTheme.colorScheme

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.hint_search_apps),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = null
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (HailData.nineKeySearch) KeyboardType.Phone else KeyboardType.Text,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus() }
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = scheme.surfaceContainerHigh,
                        unfocusedContainerColor = scheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SafetyFilterChip(
                        selected = safetyFilter == null,
                        label = stringResource(R.string.scanner_filter_all),
                        dotColor = null,
                        onClick = { safetyFilter = null }
                    )
                    SafetyFilterChip(
                        selected = safetyFilter == SafetyLevel.SAFE,
                        label = "${stringResource(R.string.scanner_safety_safe)} ($safeCount)",
                        dotColor = safetyColor(SafetyLevel.SAFE),
                        onClick = {
                            safetyFilter = if (safetyFilter == SafetyLevel.SAFE) null else SafetyLevel.SAFE
                        }
                    )
                    SafetyFilterChip(
                        selected = safetyFilter == SafetyLevel.CAUTION,
                        label = "${stringResource(R.string.scanner_safety_caution)} ($cautionCount)",
                        dotColor = safetyColor(SafetyLevel.CAUTION),
                        onClick = {
                            safetyFilter = if (safetyFilter == SafetyLevel.CAUTION) null else SafetyLevel.CAUTION
                        }
                    )
                    SafetyFilterChip(
                        selected = safetyFilter == SafetyLevel.CRITICAL,
                        label = "${stringResource(R.string.scanner_safety_critical)} ($criticalCount)",
                        dotColor = safetyColor(SafetyLevel.CRITICAL),
                        onClick = {
                            safetyFilter = if (safetyFilter == SafetyLevel.CRITICAL) null else SafetyLevel.CRITICAL
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SourcePill(
                            selected = sourceFilter == SourceFilter.ALL,
                            label = stringResource(R.string.scanner_filter_all),
                            onClick = { sourceFilter = SourceFilter.ALL }
                        )
                        SourcePill(
                            selected = sourceFilter == SourceFilter.USER,
                            label = stringResource(R.string.label_user_apps),
                            onClick = { sourceFilter = SourceFilter.USER }
                        )
                        SourcePill(
                            selected = sourceFilter == SourceFilter.SYSTEM,
                            label = stringResource(R.string.label_system_apps),
                            onClick = { sourceFilter = SourceFilter.SYSTEM }
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(16.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        SourcePill(
                            selected = stateFilter == StateFilter.FROZEN,
                            label = stringResource(R.string.label_frozen),
                            onClick = {
                                stateFilter = if (stateFilter == StateFilter.FROZEN) StateFilter.ALL else StateFilter.FROZEN
                            }
                        )
                        SourcePill(
                            selected = stateFilter == StateFilter.ACTIVE,
                            label = stringResource(R.string.label_active),
                            onClick = {
                                stateFilter = if (stateFilter == StateFilter.ACTIVE) StateFilter.ALL else StateFilter.ACTIVE
                            }
                        )
                    }

                    if (scanning) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        TextButton(
                            onClick = { runScan() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.scanner_rescan),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                Text(
                    text = if (scanning) {
                        stringResource(R.string.scanner_scanning)
                    } else {
                        "${stringResource(R.string.scanner_summary_counts, safeCount, cautionCount, criticalCount)} · ${stringResource(R.string.scanner_hold_hint)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

            when {
                scanning && allEntries.isEmpty() -> {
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
                                text = stringResource(R.string.scanner_scanning),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }

                filtered.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                tint = scheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.msg_no_matching_apps),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.packageName }) { entry ->
                            ScanEntryCard(
                                entry = entry,
                                onClick = { handleAppTap(entry) },
                                onLongClick = { openHoldActionSheet(entry) }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SafetyFilterChip(
        selected: Boolean,
        label: String,
        dotColor: Color?,
        onClick: () -> Unit
    ) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            leadingIcon = dotColor?.let { color ->
                {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            },
            label = {
                Text(
                    text = label,
                    maxLines = 1,
                    softWrap = false,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        )
    }

    @Composable
    private fun SourcePill(
        selected: Boolean,
        label: String,
        onClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 1.dp,
                color = if (selected) scheme.secondary.copy(alpha = 0.4f) else Color.Transparent
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onClick)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }

    @Composable
    private fun ScanEntryCard(
        entry: ScanEntry,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val scheme = MaterialTheme.colorScheme
        val badgeColor = safetyColor(entry.safety)
        val badgeLabel = safetyLabel(entry.safety)
        val isFrozen = entry.isFrozen
        val iconAlpha = if (isFrozen) frozenAlphaPref else 1f
        val grayscale = grayscalePref && isFrozen

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.padding(top = 2.dp)) {
                    ScannerAppIcon(
                        entry = entry,
                        grayscale = grayscale,
                        alpha = iconAlpha
                    )
                    if (isFrozen) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(scheme.surface)
                                .padding(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(colorResource(AppManager.freezeBadgeColorRes(entry.activeFreezeAction)))
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = badgeColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = badgeColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = entry.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = entry.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface.copy(alpha = 0.85f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.padding(top = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetaTag(
                            text = stringResource(
                                if (entry.isSystem) R.string.label_system_apps else R.string.label_user_apps
                            ),
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurfaceVariant
                        )
                        if (isFrozen) {
                            MetaTag(
                                text = stringResource(R.string.label_frozen),
                                containerColor = scheme.primaryContainer,
                                contentColor = scheme.onPrimaryContainer
                            )
                        }
                        if (entry.inHail) {
                            MetaTag(
                                text = stringResource(R.string.scanner_in_hail),
                                containerColor = scheme.secondaryContainer,
                                contentColor = scheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MetaTag(
        text: String,
        containerColor: Color,
        contentColor: Color
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = containerColor
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }

    @Composable
    private fun ScannerAppIcon(
        entry: ScanEntry,
        grayscale: Boolean,
        alpha: Float
    ) {
        val context = LocalContext.current
        val iconPx = with(LocalDensity.current) { 44.dp.roundToPx() }
        val synth = HailData.synthesizeAdaptiveIcons
        val bitmap by produceState<Bitmap?>(initialValue = null, entry.packageName, synth) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    AppIconCache.getOrLoadBitmap(context, entry.appInfo, HPackages.myUserId, iconPx)
                }.getOrNull()
            }
        }
        val colorFilter = remember(grayscale) {
            if (grayscale) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
        }

        val currentBitmap = bitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = entry.label,
                colorFilter = colorFilter,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .alpha(alpha)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    @Composable
    private fun safetyColor(safety: SafetyLevel): Color = when (safety) {
        SafetyLevel.SAFE -> colorResource(R.color.badge_freeze_stop)
        SafetyLevel.CAUTION -> colorResource(R.color.badge_freeze_suspend)
        SafetyLevel.CRITICAL -> colorResource(R.color.badge_freeze_disable)
    }

    @Composable
    private fun safetyLabel(safety: SafetyLevel): String = stringResource(
        when (safety) {
            SafetyLevel.SAFE -> R.string.scanner_safety_safe
            SafetyLevel.CAUTION -> R.string.scanner_safety_caution
            SafetyLevel.CRITICAL -> R.string.scanner_safety_critical
        }
    )

    private fun matchesQuery(entry: ScanEntry, query: String): Boolean =
        entry.label.contains(query, ignoreCase = true) ||
            entry.packageName.contains(query, ignoreCase = true) ||
            (HailData.nineKeySearch && NineKeySearch.search(query, entry.packageName, entry.label)) ||
            FuzzySearch.search(entry.packageName, query) ||
            FuzzySearch.search(entry.label, query) ||
            PinyinSearch.searchPinyinAll(entry.label, query)

    private fun runScan() {
        if (scanning) return
        scanning = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                allEntries = FreezeSafetyScanner.scanAll(app)
            } catch (t: Throwable) {
                HLog.e(t)
            } finally {
                scanning = false
            }
        }
    }

    private fun refreshEntryStates() {
        val snapshot = allEntries
        if (snapshot.isEmpty()) return
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                val updated = withContext(Dispatchers.Default) {
                    val checked = HailData.checkedList.mapTo(mutableSetOf()) { it.packageName }
                    snapshot.map { entry ->
                        entry.copy(
                            activeFreezeAction = AppManager.activeFreezeAction(entry.packageName, entry.appInfo),
                            inHail = entry.packageName in checked
                        )
                    }
                }
                allEntries = updated
            }
        }
    }

    private fun updateSingleEntry(packageName: String) {
        allEntries = allEntries.map { entry ->
            if (entry.packageName != packageName) entry
            else entry.copy(
                activeFreezeAction = AppManager.activeFreezeAction(packageName, entry.appInfo),
                inHail = HailData.isChecked(packageName)
            )
        }
    }

    private fun handleAppTap(entry: ScanEntry) {
        if (entry.isFrozen) {
            performSetFrozen(entry, frozen = false)
        } else {
            requestFreeze(entry)
        }
    }

    private fun openHoldActionSheet(entry: ScanEntry) {
        val statusText = when {
            entry.isFrozen -> getString(R.string.label_frozen)
            else -> getString(R.string.label_active)
        }
        val actions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.scanner_action_google_safety),
                    icon = Icons.Outlined.Public,
                    trailingText = getString(R.string.scanner_action_google_safety_hint),
                    highlighted = true,
                    onClick = { openGoogleSafetySearch(entry) }
                )
            )
            if (entry.isFrozen) {
                add(
                    SheetAction(
                        title = getString(R.string.action_unfreeze),
                        icon = Icons.Outlined.AcUnit,
                        onClick = { performSetFrozen(entry, frozen = false) }
                    )
                )
            } else {
                add(
                    SheetAction(
                        title = getString(
                            if (entry.inHail) R.string.action_freeze
                            else R.string.scanner_action_add_and_freeze
                        ),
                        icon = Icons.Outlined.AcUnit,
                        onClick = { requestFreeze(entry) }
                    )
                )
            }
            if (!entry.inHail) {
                add(
                    SheetAction(
                        title = getString(R.string.scanner_action_add_to_hail),
                        icon = Icons.Outlined.AddCircleOutline,
                        onClick = { addToHail(entry) }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_details),
                    icon = Icons.Outlined.Info,
                    onClick = {
                        HUI.startActivity(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            HPackages.packageUri(entry.packageName)
                        )
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_export_clipboard),
                    icon = Icons.Outlined.ContentCopy,
                    onClick = {
                        HUI.copyText(entry.packageName)
                        HUI.showToast(R.string.msg_text_copied, entry.packageName)
                    }
                )
            )
        }

        showAppActionSheet(
            activity = activity,
            title = entry.label,
            subtitle = entry.packageName,
            statusLabel = "$statusText · ${
                getString(
                    when (entry.safety) {
                        SafetyLevel.SAFE -> R.string.scanner_safety_safe
                        SafetyLevel.CAUTION -> R.string.scanner_safety_caution
                        SafetyLevel.CRITICAL -> R.string.scanner_safety_critical
                    }
                )
            }",
            statusHighlighted = !entry.isFrozen,
            appInfo = entry.appInfo,
            grayscaleIcon = HailData.grayscaleIcon && entry.isFrozen,
            actions = actions
        )
    }

    private fun requestFreeze(entry: ScanEntry) {
        if (entry.packageName == BuildConfig.APPLICATION_ID) {
            HUI.showToast(R.string.operation_failed, entry.label)
            return
        }
        if (entry.safety == SafetyLevel.SAFE) {
            performAddAndFreeze(entry)
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(getString(R.string.scanner_warn_freeze_title, entry.label))
            .setMessage(getString(R.string.scanner_warn_freeze_message, entry.reason))
            .setPositiveButton(R.string.scanner_freeze_anyway) { _, _ ->
                performAddAndFreeze(entry)
            }
            .setNeutralButton(R.string.scanner_action_google_short) { _, _ ->
                openGoogleSafetySearch(entry)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun addToHail(entry: ScanEntry) {
        if (!HailData.isChecked(entry.packageName)) {
            HailData.addCheckedApp(entry.packageName)
            HUI.showToast(R.string.scanner_msg_added, entry.label)
            updateSingleEntry(entry.packageName)
        }
    }

    private fun performAddAndFreeze(entry: ScanEntry) {
        if (HailData.workingMode == HailData.MODE_DEFAULT) {
            MaterialAlertDialogBuilder(activity).setMessage(R.string.msg_guide)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        if (!HailData.isChecked(entry.packageName)) {
            HailData.addCheckedApp(entry.packageName)
        }
        performSetFrozen(entry, frozen = true)
    }

    private fun performSetFrozen(entry: ScanEntry, frozen: Boolean) {
        if (HailData.workingMode == HailData.MODE_DEFAULT) {
            MaterialAlertDialogBuilder(activity).setMessage(R.string.msg_guide)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        if (HailData.workingMode == HailData.MODE_SHIZUKU_HIDE) {
            val isRoot = runCatching { HShizuku.isRoot }.getOrDefault(true)
            if (!isRoot) {
                MaterialAlertDialogBuilder(activity).setMessage(R.string.shizuku_hide_adb)
                    .setPositiveButton(android.R.string.ok, null).show()
                return
            }
        }
        val ok = AppManager.setAppFrozen(entry.packageName, frozen)
        if (ok) {
            HUI.showToast(
                if (frozen) R.string.msg_freeze else R.string.msg_unfreeze,
                entry.label
            )
        } else {
            HUI.showToast(R.string.permission_denied)
        }
        updateSingleEntry(entry.packageName)
    }

    private fun openGoogleSafetySearch(entry: ScanEntry) {
        val url = FreezeSafetyScanner.buildGoogleSafetySearchUrl(entry.label, entry.packageName)
        if (!HUI.openLink(url)) {
            HUI.showToast(R.string.scanner_no_browser)
        }
    }
}
