package com.hailnext.app.ui.home

import androidx.appcompat.app.AppCompatDialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.EditText
import android.widget.ImageButton
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppInfo
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailApi.addTag
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HomeFolder
import com.hailnext.app.app.HomeShortcut
import com.hailnext.app.databinding.DialogInputBinding
import com.hailnext.app.databinding.FragmentPagerBinding
import com.hailnext.app.extensions.*
import com.hailnext.app.ui.api.AddShortcutActivity
import com.hailnext.app.ui.api.EditItemActivity
import com.hailnext.app.ui.main.AppPickerDialog
import com.hailnext.app.ui.main.MainFragment
import com.hailnext.app.ui.main.SheetAction
import com.hailnext.app.ui.main.SheetFooterButton
import com.hailnext.app.ui.main.showAppActionSheet
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import com.hailnext.app.work.HWork
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.Collator

class PagerFragment : MainFragment(), PagerAdapter.OnItemClickListener, PagerAdapter.OnItemLongClickListener,
    MenuProvider {
    private var query: String = String()
    private var _binding: FragmentPagerBinding? = null
    private val binding get() = _binding!!
    private lateinit var pagerAdapter: PagerAdapter
    private var dragHelper: HomeDragFolderHelper? = null
    private var folderDialog: AppCompatDialog? = null
    private var folderDialogTick by mutableIntStateOf(0)
    private var multiselectMenuItem: MenuItem? = null
    private var multiselectButton: ImageButton? = null
    private var latestVisibleApps: List<AppInfo> = emptyList()
    private var multiselect: Boolean
        set(value) {
            (parentFragment as HomeFragment).multiselect = value
        }
        get() = (parentFragment as HomeFragment).multiselect
    private val selectedList get() = (parentFragment as HomeFragment).selectedList
    private val tabs: TabLayout? get() = (parentFragment as? HomeFragment)?.binding?.tabs
    private val pageTagId: Int? get() = arguments?.takeIf { it.containsKey(ARG_TAG_ID) }?.getInt(ARG_TAG_ID)
    private val tag: Pair<String, Int>?
        get() = pageTagId?.let { id -> HailData.tags.find { it.second == id } }
            ?: tabs?.let { HailData.visibleHomeTags.getOrNull(it.selectedTabPosition) }
    val isSearching: Boolean get() = query.isNotEmpty()

    fun refreshData() {
        if (view != null) updateCurrentList()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val menuHost = requireActivity() as MenuHost
        menuHost.addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
        _binding = FragmentPagerBinding.inflate(inflater, container, false)
        pagerAdapter = PagerAdapter(selectedList).apply {
            onItemClickListener = this@PagerFragment
            onItemLongClickListener = this@PagerFragment
        }
        binding.recyclerView.run {
            layoutManager = GridLayoutManager(
                activity, resources.getInteger(
                    if (HailData.compactIcon) R.integer.home_span_compact else R.integer.home_span
                )
            )
            adapter = pagerAdapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    super.onScrollStateChanged(recyclerView, newState)
                    when (newState) {
                        RecyclerView.SCROLL_STATE_IDLE -> activity.fab.extend()
                        RecyclerView.SCROLL_STATE_DRAGGING -> activity.fab.shrink()
                    }
                }
            })
            applyDefaultInsetter { paddingRelative(isRtl, bottom = isLandscape) }

        }

        dragHelper = HomeDragFolderHelper(
            recyclerView = binding.recyclerView,
            overlayContainer = binding.root,
            swipeRefreshLayout = binding.refresh,
            canStartDrag = { !multiselect && query.isEmpty() },
            setPagerSwipeEnabled = { enabled ->
                (parentFragment as? HomeFragment)?.setPagerUserInputEnabled(enabled)
            },
            currentItemAt = { pos -> pagerAdapter.currentList.getOrNull(pos) },
            onStationaryLongClick = { item -> onItemLongClick(item) },
            onDropToCreateFolder = { dragged, target -> handleDropCreateFolder(dragged, target) },
            onDropIntoFolder = { dragged, folderItem -> handleDropIntoFolder(dragged, folderItem) }
        ).also { binding.recyclerView.addOnItemTouchListener(it) }

        binding.emptyAddBtn.setOnClickListener {
            val navBar = activity.findViewById<NavigationBarView>(R.id.bottom_nav)
                ?: activity.findViewById<NavigationBarView>(R.id.nav_rail)
            if (navBar != null) {
                navBar.selectedItemId = R.id.nav_apps
            } else {
                findNavController().navigate(R.id.nav_apps)
            }
        }
        binding.emptyAddShortcutBtn.setOnClickListener {
            openAddShortcuts()
        }

        binding.refresh.apply {
            setOnRefreshListener {
                updateCurrentList()
                binding.refresh.isRefreshing = false
            }
            applyDefaultInsetter { marginRelative(isRtl, start = !isLandscape, end = true) }
        }
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        updateCurrentList()
        updateBarTitle()
        activity.appbar.setLiftOnScrollTargetView(binding.recyclerView)
        activity.fab.setOnClickListener {
            if (multiselect && selectedList.isNotEmpty()) {
                setListFrozen(true, selectedList.filterNot { it.whitelisted })
                deselect()
            } else {
                setListFrozen(
                    true,
                    visibleHomeApps().filterNot { it.whitelisted }
                )
            }
        }
        activity.fab.setOnLongClickListener {
            setListFrozen(true)
            true
        }
    }

    override fun onPause() {
        super.onPause()
        dragHelper?.reset()
    }

    private fun extractHomeApps(items: List<HomeItem>): List<AppInfo> = items.flatMap { item ->
        when (item) {
            is HomeItem.App -> listOf(item.appInfo)
            is HomeItem.Folder -> item.folder.resolveApps()
            is HomeItem.Shortcut -> emptyList()
        }
    }.distinctBy { it.packageName }

    private fun visibleHomeApps(): List<AppInfo> = extractHomeApps(pagerAdapter.currentList)

    private fun areAllTabAppsSelected(apps: List<AppInfo> = latestVisibleApps): Boolean =
        apps.isNotEmpty() && apps.all { it in selectedList }

    private fun updateCurrentList() {
        if (HailData.removeUninstalledApps) HailData.pruneUninstalledApps()
        val activeId = tag?.second
        val isSearching = query.isNotEmpty()
        val tagFolders = if (!isSearching && activeId != null) {
            HailData.folders.filter { activeId in it.tagIdList }
        } else {
            emptyList()
        }
        val groupedApps = if (!isSearching) {
            tagFolders.flatMapTo(mutableSetOf()) { it.appPackages }
        } else {
            emptySet()
        }
        val groupedShortcuts = if (!isSearching) {
            tagFolders.flatMapTo(mutableSetOf()) { it.shortcutIds }
        } else {
            emptySet()
        }

        val matchedFolders = if (HailData.homeFilterWhitelistedOnly) {
            emptyList()
        } else {
            tagFolders.mapNotNull { folder ->
                val item = HomeItem.Folder(folder)
                val frozen = item.state == AppInfo.State.FROZEN
                val matchesState = (HailData.homeFilterFrozen && frozen) || (HailData.homeFilterUnfrozen && !frozen)
                if (matchesState) item else null
            }
        }
        val matchedApps = HailData.checkedList.mapNotNull { info ->
            val matchesScope = if (!isSearching) {
                activeId != null && activeId in info.tagIdList && info.packageName !in groupedApps
            } else {
                matchesSearchQuery(info.packageName, info.name.toString())
            }
            val frozen = AppManager.isAppFrozen(info.packageName)
            val matchesState = (HailData.homeFilterFrozen && frozen) || (HailData.homeFilterUnfrozen && !frozen)
            val matchesWhitelist = !HailData.homeFilterWhitelistedOnly || info.whitelisted
            if (matchesScope && matchesState && matchesWhitelist) HomeItem.App(info) else null
        }
        val matchedShortcuts = if (HailData.homeFilterWhitelistedOnly) {
            emptyList()
        } else {
            HailData.shortcuts.mapNotNull { shortcut ->
                val matchesScope = if (!isSearching) {
                    activeId != null && activeId in shortcut.tagIdList && shortcut.id !in groupedShortcuts
                } else {
                    matchesSearchQuery(shortcut.targetPackage, shortcut.label)
                }
                val frozen = shortcut.targetPackage.isNotEmpty() && AppManager.isAppFrozen(shortcut.targetPackage)
                val matchesState = (HailData.homeFilterFrozen && frozen) || (HailData.homeFilterUnfrozen && !frozen)
                if (matchesScope && matchesState) HomeItem.Shortcut(shortcut) else null
            }
        }
        (matchedFolders + matchedApps + matchedShortcuts).sortedWith(buildHomeComparator()).let { items ->
            binding.empty.isVisible = items.isEmpty()
            val targetSpan = resources.getInteger(if (HailData.compactIcon) R.integer.home_span_compact else R.integer.home_span)
            (binding.recyclerView.layoutManager as? GridLayoutManager)?.let { lm ->
                if (lm.spanCount != targetSpan) lm.spanCount = targetSpan
            }
            latestVisibleApps = extractHomeApps(items)
            pagerAdapter.syncVisualPrefs()
            pagerAdapter.submitList(items)
            folderDialogTick++
            updateMultiselectButton(latestVisibleApps)
            app.setAutoFreezeService()
        }
    }

    private fun matchesSearchQuery(pkg: String, label: String): Boolean =
        AppPickerDialog.matchesPickerQuery(pkg, label, query)

    private fun buildHomeComparator(): Comparator<HomeItem> {
        val collator = Collator.getInstance()
        return Comparator { a, b ->
            if (a.pinned != b.pinned) return@Comparator if (a.pinned) -1 else 1
            val result = when (HailData.homeSortBy) {
                HailData.SORT_INSTALL -> {
                    val tA = a.targetPackage.takeIf { it.isNotEmpty() }
                        ?.let { HPackages.getUnhiddenPackageInfoOrNull(it)?.firstInstallTime ?: 0L } ?: 0L
                    val tB = b.targetPackage.takeIf { it.isNotEmpty() }
                        ?.let { HPackages.getUnhiddenPackageInfoOrNull(it)?.firstInstallTime ?: 0L } ?: 0L
                    tA.compareTo(tB)
                }

                HailData.SORT_UPDATE -> {
                    val tA = a.targetPackage.takeIf { it.isNotEmpty() }
                        ?.let { HPackages.getUnhiddenPackageInfoOrNull(it)?.lastUpdateTime ?: 0L } ?: 0L
                    val tB = b.targetPackage.takeIf { it.isNotEmpty() }
                        ?.let { HPackages.getUnhiddenPackageInfoOrNull(it)?.lastUpdateTime ?: 0L } ?: 0L
                    tB.compareTo(tA)
                }

                HailData.SORT_STATE -> {
                    fun priority(state: AppInfo.State) = when (state) {
                        AppInfo.State.UNFROZEN -> 0
                        AppInfo.State.FROZEN -> 1
                        AppInfo.State.NOT_FOUND -> 2
                    }
                    priority(a.state).compareTo(priority(b.state))
                }

                else -> 0
            }
            if (result != 0) result else collator.compare(a.label.toString(), b.label.toString())
        }
    }

    private fun appStateLabel(packageName: String): String = when {
        HPackages.getApplicationInfoOrNull(packageName) == null -> getString(R.string.state_uninstalled)
        HPackages.isAppDisabled(packageName) -> getString(R.string.state_disabled)
        HPackages.isAppHidden(packageName) -> getString(R.string.state_hidden)
        HPackages.isAppSuspended(packageName) -> getString(R.string.state_suspended)
        else -> getString(R.string.state_running)
    }

    private fun actionLabel(action: String?): String = getString(AppManager.actionDisplayRes(action))

    private fun updateBarTitle() {
        activity.supportActionBar?.title =
            if (multiselect) getString(R.string.msg_selected, selectedList.size.toString())
            else getString(R.string.app_name)
        activity.fab.text =
            if (multiselect && selectedList.isNotEmpty()) getString(R.string.msg_selected, selectedList.size.toString())
            else getString(R.string.action_freeze)
    }

    override fun onItemClick(item: HomeItem) {
        when (item) {
            is HomeItem.App -> onAppClick(item.appInfo)
            is HomeItem.Shortcut -> onShortcutClick(item.shortcut)
            is HomeItem.Folder -> if (!multiselect) showFolderPopup(item.folder.id)
        }
    }

    private fun onAppClick(info: AppInfo) {
        if (multiselect) {
            if (info in selectedList) selectedList.remove(info)
            else selectedList.add(info)
            updateCurrentList()
            updateBarTitle()
            return
        }
        if (info.applicationInfo == null) {
            Snackbar.make(activity.fab, R.string.app_not_installed, Snackbar.LENGTH_LONG)
                .setAction(R.string.action_remove_home) { removeCheckedApp(info.packageName) }.show()
            return
        }
        launchApp(info.packageName)
    }

    private fun onShortcutClick(shortcut: HomeShortcut) {
        if (multiselect) return
        val res = AppShortcutCatalog.launchShortcut(activity, shortcut)
        if (res.unfrozenChanged) updateCurrentList()
        when (res.outcome) {
            AppShortcutCatalog.LaunchOutcome.LAUNCHED -> {}
            AppShortcutCatalog.LaunchOutcome.NOT_INSTALLED -> {
                Snackbar.make(activity.fab, R.string.app_not_installed, Snackbar.LENGTH_LONG)
                    .setAction(R.string.action_remove_home) {
                        HailData.removeShortcut(shortcut.id)
                        updateCurrentList()
                    }.show()
            }
            AppShortcutCatalog.LaunchOutcome.PERMISSION_DENIED -> HUI.showToast(R.string.permission_denied)
            AppShortcutCatalog.LaunchOutcome.FAILED -> HUI.showToast(R.string.activity_not_found)
        }
    }

    override fun onItemLongClick(item: HomeItem): Boolean = when (item) {
        is HomeItem.App -> onAppLongClick(item.appInfo)
        is HomeItem.Shortcut -> onShortcutLongClick(item.shortcut)
        is HomeItem.Folder -> onFolderLongClick(item.folder)
    }

    private fun onAppLongClick(info: AppInfo, extraActions: List<SheetAction> = emptyList()): Boolean {
        if (info.applicationInfo == null && (!multiselect || info !in selectedList)) {
            exportToClipboard(listOf(info))
            return true
        }
        if (info in selectedList) {
            onMultiSelect()
            return true
        }
        val pkg = info.packageName
        val frozen = AppManager.isAppFrozen(pkg)
        val actionLabelText = getString(if (frozen) R.string.action_unfreeze else R.string.action_freeze)
        val supported = AppManager.supportedActions()
        val sheetActions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.action_launch),
                    icon = Icons.AutoMirrored.Outlined.Launch,
                    highlighted = true,
                    onClick = {
                        dismissFolderDialog()
                        launchApp(pkg)
                    }
                )
            )
            addAll(extraActions)
            add(
                SheetAction(
                    title = actionLabelText,
                    icon = if (frozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit,
                    onClick = { setListFrozen(!frozen, listOf(info)) }
                )
            )
            if (info.applicationInfo != null &&
                pkg != BuildConfig.APPLICATION_ID &&
                HailData.killMethod != HailData.KILL_METHOD_NONE
            ) {
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_app),
                        icon = Icons.Outlined.StopCircle,
                        onClick = { killAppsAsync(listOf(info)) }
                    )
                )
            }
            if (HTarget.P && HailData.isBackgroundRestrictedByKill(pkg)) {
                add(
                    SheetAction(
                        title = getString(R.string.action_allow_background),
                        icon = Icons.Outlined.PlayCircleOutline,
                        onClick = {
                            lifecycleScope.launch {
                                val allowed = withContext(Dispatchers.IO) {
                                    AppManager.allowBackground(pkg)
                                }
                                HUI.showToast(if (allowed) R.string.status_active else R.string.permission_denied)
                                updateCurrentList()
                            }
                        }
                    )
                )
            }
            if (pkg != BuildConfig.APPLICATION_ID) {
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_on_launch),
                        icon = Icons.Outlined.Cancel,
                        trailingText = info.killAppsOnLaunch.takeIf { it.isNotEmpty() }?.size?.toString(),
                        onClick = { killOnLaunchDialog(info) }
                    )
                )
                val bootKillEnabled = HailData.isKillOnBoot(pkg)
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_on_boot),
                        icon = Icons.Outlined.RestartAlt,
                        trailingText = if (bootKillEnabled) getString(R.string.label_enabled) else null,
                        onClick = {
                            HailData.setKillOnBoot(pkg, !bootKillEnabled)
                            updateCurrentList()
                        }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_edit),
                    icon = Icons.Outlined.Edit,
                    trailingText = info.customLabel,
                    onClick = { startActivity(EditItemActivity.intentForApp(activity, pkg)) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_deferred_task),
                    icon = Icons.Outlined.Schedule,
                    onClick = {
                        val values = resources.getIntArray(R.array.deferred_task_values)
                        val entries = Array(values.size) { i ->
                            resources.getQuantityString(R.plurals.deferred_task_entry, values[i], values[i])
                        }
                        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_deferred_task)
                            .setItems(entries) { _, i ->
                                HWork.setDeferredFrozen(pkg, !frozen, values[i].toLong())
                                Snackbar.make(
                                    activity.fab, resources.getQuantityString(
                                        R.plurals.msg_deferred_task, values[i], values[i], actionLabelText, info.name
                                    ), Snackbar.LENGTH_INDEFINITE
                                ).setAction(R.string.action_undo) { HWork.cancelWork(pkg) }.show()
                            }.setNegativeButton(android.R.string.cancel, null).show()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_tag_set),
                    icon = Icons.AutoMirrored.Outlined.Label,
                    trailingText = info.tagIdList.mapNotNull { id ->
                        HailData.tags.find { it.second == id }?.first
                    }.joinToString(", ").ifEmpty { null },
                    onClick = { tagDialog(info) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_supporting_apps),
                    icon = Icons.Outlined.Link,
                    trailingText = info.supportingApps.takeIf { it.isNotEmpty() }?.size?.toString(),
                    onClick = { supportingAppsDialog(info) }
                )
            )
            if (supported.size > 1) {
                add(
                    SheetAction(
                        title = getString(R.string.freeze_method),
                        icon = Icons.Outlined.Tune,
                        trailingText = actionLabel(info.freezeMethod),
                        onClick = { freezeMethodDialog(listOf(info)) }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(if (info.pinned) R.string.action_unpin else R.string.action_pin),
                    icon = Icons.Outlined.PushPin,
                    onClick = {
                        info.pinned = !info.pinned
                        HailData.saveApps()
                        updateCurrentList()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(if (info.whitelisted) R.string.action_remove_whitelist else R.string.action_whitelist),
                    icon = Icons.Outlined.Lock,
                    onClick = {
                        info.whitelisted = !info.whitelisted
                        HailData.saveApps()
                        updateCurrentList()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(
                        if (info.keepFrozen) R.string.action_remove_keep_frozen else R.string.action_keep_frozen
                    ),
                    icon = Icons.Outlined.Shield,
                    trailingText = if (!info.keepFrozen && info.effectiveKeepFrozen) {
                        getString(R.string.keep_frozen_by_tag)
                    } else null,
                    onClick = {
                        info.keepFrozen = !info.keepFrozen
                        HailData.saveApps()
                        updateCurrentList()
                    }
                )
            )
            if (info.applicationInfo != null && AppShortcutCatalog.hasShortcutsForPackage(activity, pkg)) {
                add(
                    SheetAction(
                        title = getString(R.string.action_app_shortcuts),
                        icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        onClick = { openAddShortcuts(pkg) }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_add_pin_shortcut),
                    icon = Icons.AutoMirrored.Outlined.Shortcut,
                    onClick = {
                        tabs?.takeIf { it.tabCount > 1 }?.let {
                            MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_unfreeze_tag)
                                .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                                    HShortcuts.addPinShortcut(
                                        info,
                                        pkg,
                                        info.name,
                                        HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg)
                                            .addTag(HailData.tags[index].first)
                                    )
                                }.setPositiveButton(R.string.action_skip) { _, _ ->
                                    HShortcuts.addPinShortcut(
                                        info, pkg, info.name, HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg)
                                    )
                                }.setNegativeButton(android.R.string.cancel, null).show()
                        } ?: HShortcuts.addPinShortcut(
                            info, pkg, info.name, HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg)
                        )
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_export_clipboard),
                    icon = Icons.Outlined.ContentCopy,
                    onClick = { exportToClipboard(listOf(info)) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_remove_home),
                    icon = Icons.Outlined.DeleteOutline,
                    destructive = true,
                    onClick = { removeCheckedApp(pkg) }
                )
            )
            if (frozen) {
                add(
                    SheetAction(
                        title = getString(R.string.action_unfreeze_remove_home),
                        icon = Icons.Outlined.DeleteSweep,
                        destructive = true,
                        onClick = {
                            setListFrozen(false, listOf(info), false)
                            if (!AppManager.isAppFrozen(pkg)) removeCheckedApp(pkg)
                        }
                    )
                )
            }
        }
        showAppActionSheet(
            activity = activity,
            title = info.name.toString(),
            subtitle = pkg,
            statusLabel = appStateLabel(pkg),
            statusHighlighted = !frozen && info.state != AppInfo.State.NOT_FOUND,
            appInfo = info.applicationInfo,
            grayscaleIcon = HailData.grayscaleIcon && frozen,
            actions = sheetActions,
            secondaryButton = SheetFooterButton(getString(R.string.action_details)) {
                HUI.startActivity(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, HPackages.packageUri(pkg))
            }
        )
        return true
    }

    private fun onShortcutLongClick(
        shortcut: HomeShortcut,
        extraActions: List<SheetAction> = emptyList()
    ): Boolean {
        if (multiselect) return true
        val targetPkg = shortcut.targetPackage
        val installedInfo = targetPkg.takeIf { it.isNotEmpty() }?.let { HPackages.getApplicationInfoOrNull(it) }
        val frozen = targetPkg.isNotEmpty() && AppManager.isAppFrozen(targetPkg)
        val targetLabel = installedInfo?.loadLabel(app.packageManager)?.toString() ?: targetPkg
        val iconSizePx = resources.getDimensionPixelSize(R.dimen.app_icon_size)
        val iconBitmap = AppIconCache.getOrLoadShortcutBitmap(activity, shortcut, iconSizePx)

        val sheetActions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.action_launch),
                    icon = Icons.AutoMirrored.Outlined.Launch,
                    highlighted = true,
                    onClick = {
                        dismissFolderDialog()
                        onShortcutClick(shortcut)
                    }
                )
            )
            addAll(extraActions)
            add(
                SheetAction(
                    title = getString(R.string.action_edit),
                    icon = Icons.Outlined.Edit,
                    onClick = { startActivity(EditItemActivity.intentForShortcut(activity, shortcut.id)) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_tag_set),
                    icon = Icons.AutoMirrored.Outlined.Label,
                    trailingText = shortcut.tagIdList.mapNotNull { id ->
                        HailData.tags.find { it.second == id }?.first
                    }.joinToString(", ").ifEmpty { null },
                    onClick = { shortcutTagDialog(shortcut) }
                )
            )
            if (installedInfo != null &&
                targetPkg != BuildConfig.APPLICATION_ID &&
                HailData.workingMode != HailData.MODE_DEFAULT
            ) {
                add(
                    SheetAction(
                        title = getString(
                            if (frozen) R.string.shortcut_unfreeze_target else R.string.shortcut_freeze_target,
                            targetLabel
                        ),
                        icon = if (frozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit,
                        onClick = {
                            if (AppManager.setAppFrozen(targetPkg, !frozen)) {
                                updateCurrentList()
                                HUI.showToast(if (!frozen) R.string.msg_freeze else R.string.msg_unfreeze, targetLabel)
                            } else {
                                HUI.showToast(R.string.permission_denied)
                            }
                        }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_add_pin_shortcut),
                    icon = Icons.AutoMirrored.Outlined.Shortcut,
                    onClick = { HShortcuts.pinHomeShortcut(shortcut) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_remove_home),
                    icon = Icons.Outlined.DeleteOutline,
                    destructive = true,
                    onClick = {
                        HailData.removeShortcut(shortcut.id)
                        updateCurrentList()
                    }
                )
            )
        }

        val statusText = when {
            targetPkg.isEmpty() -> getString(R.string.tab_app_sub_shortcuts)
            installedInfo == null -> getString(R.string.state_uninstalled)
            else -> appStateLabel(targetPkg)
        }
        showAppActionSheet(
            activity = activity,
            title = shortcut.label,
            subtitle = targetPkg.ifEmpty { null },
            statusLabel = statusText,
            statusHighlighted = !frozen && shortcut.state != AppInfo.State.NOT_FOUND,
            customIcon = iconBitmap,
            grayscaleIcon = HailData.grayscaleIcon && frozen,
            actions = sheetActions,
            secondaryButton = targetPkg.takeIf { it.isNotEmpty() }?.let { pkg ->
                SheetFooterButton(getString(R.string.action_details)) {
                    HUI.startActivity(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, HPackages.packageUri(pkg))
                }
            }
        )
        return true
    }

    private fun openAddShortcuts(packageFilter: String? = null) {
        val activeId = tag?.second ?: HailData.activeTagId
        startActivity(AddShortcutActivity.createIntent(activity, activeId, packageFilter))
    }

    private fun dismissFolderDialog() {
        folderDialog?.dismiss()
        folderDialog = null
    }

    private fun extractPackageAndShortcut(item: HomeItem): Pair<String?, String?> = when (item) {
        is HomeItem.App -> item.appInfo.packageName to null
        is HomeItem.Shortcut -> null to item.shortcut.id
        is HomeItem.Folder -> null to null
    }

    private fun handleDropCreateFolder(dragged: HomeItem, target: HomeItem) {
        val activeId = tag?.second ?: HailData.activeTagId
        val (firstApp, firstSc) = extractPackageAndShortcut(dragged)
        val (secondApp, secondSc) = extractPackageAndShortcut(target)
        if ((firstApp == null && firstSc == null) || (secondApp == null && secondSc == null)) return
        val created = HailData.createFolder(
            name = getString(R.string.folder_default_name),
            tagId = activeId,
            firstAppPkg = firstApp,
            firstShortcutId = firstSc,
            secondAppPkg = secondApp,
            secondShortcutId = secondSc
        )
        updateCurrentList()
        HUI.showToast(R.string.msg_folder_created, created.name)
    }

    private fun handleDropIntoFolder(dragged: HomeItem, folderItem: HomeItem.Folder) {
        when (dragged) {
            is HomeItem.App, is HomeItem.Shortcut -> {
                val (appPkg, scId) = extractPackageAndShortcut(dragged)
                if (HailData.addItemToFolder(folderItem.folder.id, appPkg, scId)) {
                    updateCurrentList()
                    HUI.showToast(R.string.msg_added_to_folder, folderItem.folder.name)
                }
            }
            is HomeItem.Folder -> {
                if (dragged.folder.id == folderItem.folder.id) return
                var added = false
                dragged.folder.appPackages.toList().forEach { pkg ->
                    if (HailData.addItemToFolder(folderItem.folder.id, pkg, null)) added = true
                }
                dragged.folder.shortcutIds.toList().forEach { scId ->
                    if (HailData.addItemToFolder(folderItem.folder.id, null, scId)) added = true
                }
                HailData.deleteFolder(dragged.folder.id, save = true)
                updateCurrentList()
                if (added) {
                    HUI.showToast(R.string.msg_added_to_folder, folderItem.folder.name)
                }
            }
        }
    }

    private fun showFolderPopup(folderId: String) {
        dismissFolderDialog()
        val dialog = AppCompatDialog(activity).apply {
            supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setCanceledOnTouchOutside(true)
            setOnDismissListener {
                if (folderDialog === this) folderDialog = null
            }
        }
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    FolderPopupContent(
                        folderId = folderId,
                        onDismiss = { dismissFolderDialog() }
                    )
                }
            }
        }
        dialog.setContentView(composeView)
        folderDialog = dialog
        dialog.show()
        val dm = resources.displayMetrics
        val maxWidth = (400f * dm.density).toInt()
        val targetWidth = (dm.widthPixels * 0.90f).toInt().coerceAtMost(maxWidth)
        dialog.window?.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    @Composable
    private fun FolderPopupContent(
        folderId: String,
        onDismiss: () -> Unit
    ) {
        val tick = folderDialogTick
        val folder = remember(tick, folderId) { HailData.getFolder(folderId) }
        if (folder == null || folder.totalCount == 0) {
            LaunchedEffect(folderId, tick) { onDismiss() }
            return
        }
        val apps = remember(tick, folder) { folder.resolveApps() }
        val shortcuts = remember(tick, folder) { folder.resolveShortcuts() }
        val memberItems = remember(tick, apps, shortcuts) {
            (apps.map { HomeItem.App(it) } + shortcuts.map { HomeItem.Shortcut(it) })
                .sortedWith(buildHomeComparator())
        }
        if (memberItems.isEmpty()) {
            LaunchedEffect(folderId, tick) { onDismiss() }
            return
        }
        val iconSizePx = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { renameFolderDialog(folder) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = getString(R.string.title_rename_folder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = pluralStringResource(
                                R.plurals.folder_item_count,
                                memberItems.size,
                                memberItems.size
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (apps.isNotEmpty()) {
                        IconButton(onClick = { freezeFolderApps(folder, frozen = false) }) {
                            Icon(
                                imageVector = Icons.Outlined.WbSunny,
                                contentDescription = getString(R.string.action_unfreeze_folder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { freezeFolderApps(folder, frozen = true) }) {
                            Icon(
                                imageVector = Icons.Outlined.AcUnit,
                                contentDescription = getString(R.string.action_freeze_folder),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = { onFolderLongClick(folder) }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = getString(R.string.action_open_folder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(memberItems, key = { it.stableId }) { item ->
                        FolderItemCell(
                            item = item,
                            refreshTick = tick,
                            iconSizePx = iconSizePx,
                            onClick = {
                                dismissFolderDialog()
                                when (item) {
                                    is HomeItem.App -> onAppClick(item.appInfo)
                                    is HomeItem.Shortcut -> onShortcutClick(item.shortcut)
                                    is HomeItem.Folder -> {}
                                }
                            },
                            onLongClick = {
                                val moveOutAction = SheetAction(
                                    title = getString(R.string.action_move_out_of_folder),
                                    icon = Icons.AutoMirrored.Outlined.DriveFileMove,
                                    onClick = {
                                        val (appPkg, scId) = extractPackageAndShortcut(item)
                                        HailData.removeItemFromFolder(
                                            folderId = folder.id,
                                            appPackage = appPkg,
                                            shortcutId = scId,
                                            dissolveSingle = true
                                        )
                                        folderDialogTick++
                                        updateCurrentList()
                                        if (HailData.getFolder(folder.id) == null) dismissFolderDialog()
                                    }
                                )
                                when (item) {
                                    is HomeItem.App -> onAppLongClick(item.appInfo, listOf(moveOutAction))
                                    is HomeItem.Shortcut -> onShortcutLongClick(item.shortcut, listOf(moveOutAction))
                                    is HomeItem.Folder -> {}
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.folder_hold_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FolderItemCell(
        item: HomeItem,
        refreshTick: Int,
        iconSizePx: Int,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val context = LocalContext.current
        val iconBitmap by produceState<Bitmap?>(initialValue = null, item.stableId, refreshTick, iconSizePx) {
            value = withContext(Dispatchers.IO) {
                when (item) {
                    is HomeItem.App -> item.appInfo.applicationInfo?.let {
                        AppIconCache.getOrLoadBitmap(context, it, HPackages.myUserId, iconSizePx)
                    }
                    is HomeItem.Shortcut -> AppIconCache.getOrLoadShortcutBitmap(context, item.shortcut, iconSizePx)
                    is HomeItem.Folder -> null
                }
            }
        }
        val pkg = item.targetPackage
        val frozen = item.state == AppInfo.State.FROZEN
        val freezeAction = if (frozen && pkg.isNotEmpty()) AppManager.activeFreezeAction(pkg) else null
        val appInfo = (item as? HomeItem.App)?.appInfo
        val grayscaleFilter = remember {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.size(56.dp)) {
                val bmp = iconBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.label.toString(),
                        colorFilter = if (HailData.grayscaleIcon && frozen) grayscaleFilter else null,
                        modifier = Modifier
                            .size(48.dp)
                            .align(Alignment.Center)
                            .alpha(if (frozen) HailData.frozenIconAlpha else 1f)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Apps,
                        contentDescription = item.label.toString(),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.Center)
                    )
                }

                if (appInfo?.effectiveKeepFrozen == true) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.TopStart)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_outline_shield),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }

                if (appInfo?.whitelisted == true) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomStart)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_outline_lock),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }

                if (frozen) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_frozen),
                            contentDescription = null,
                            tint = colorResource(AppManager.freezeBadgeColorRes(freezeAction)),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            if (!HailData.hideHomeLabels) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.label.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    private fun onFolderLongClick(folder: HomeFolder): Boolean {
        if (multiselect) return true
        val apps = folder.resolveApps()
        val iconSizePx = resources.getDimensionPixelSize(R.dimen.app_icon_size)
        val previewBitmap = AppIconCache.renderFolderPreviewBitmap(activity, folder, iconSizePx)
        val folderStateFrozen = HomeItem.Folder(folder).state == AppInfo.State.FROZEN

        val sheetActions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.action_open_folder),
                    icon = Icons.Outlined.FolderOpen,
                    highlighted = true,
                    onClick = { showFolderPopup(folder.id) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_rename),
                    icon = Icons.Outlined.Edit,
                    trailingText = folder.name,
                    onClick = { renameFolderDialog(folder) }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_add_apps),
                    icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                    onClick = { addAppsToFolderDialog(folder) }
                )
            )
            if (apps.any { !it.whitelisted }) {
                add(
                    SheetAction(
                        title = getString(R.string.action_freeze_folder),
                        icon = Icons.Outlined.AcUnit,
                        onClick = { freezeFolderApps(folder, frozen = true) }
                    )
                )
            }
            if (apps.any { !it.effectiveKeepFrozen }) {
                add(
                    SheetAction(
                        title = getString(R.string.action_unfreeze_folder),
                        icon = Icons.Outlined.WbSunny,
                        onClick = { freezeFolderApps(folder, frozen = false) }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_tag_set),
                    icon = Icons.AutoMirrored.Outlined.Label,
                    trailingText = folder.tagIdList.mapNotNull { id ->
                        HailData.tags.find { it.second == id }?.first
                    }.joinToString(", ").ifEmpty { null },
                    onClick = { folderTagDialog(folder) }
                )
            )
            add(
                SheetAction(
                    title = getString(if (folder.pinned) R.string.action_unpin else R.string.action_pin),
                    icon = Icons.Outlined.PushPin,
                    onClick = {
                        folder.pinned = !folder.pinned
                        HailData.saveFolders()
                        updateCurrentList()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_ungroup_folder),
                    icon = Icons.Outlined.FolderOff,
                    destructive = true,
                    onClick = {
                        HailData.deleteFolder(folder.id)
                        dismissFolderDialog()
                        updateCurrentList()
                    }
                )
            )
        }

        val itemCountLabel = resources.getQuantityString(
            R.plurals.folder_item_count,
            folder.totalCount,
            folder.totalCount
        )
        showAppActionSheet(
            activity = activity,
            title = folder.name,
            subtitle = itemCountLabel,
            statusLabel = getString(
                if (folderStateFrozen) R.string.filter_frozen_apps else R.string.filter_unfrozen_apps
            ),
            statusHighlighted = !folderStateFrozen,
            customIcon = previewBitmap,
            actions = sheetActions
        )
        return true
    }

    private fun freezeFolderApps(folder: HomeFolder, frozen: Boolean) {
        val targets = folder.resolveApps().filter { info ->
            if (frozen) !info.whitelisted else !info.effectiveKeepFrozen
        }
        setListFrozen(frozen, targets)
    }

    private fun renameFolderDialog(folder: HomeFolder) {
        val dialogBinding = DialogInputBinding.inflate(layoutInflater)
        dialogBinding.inputLayout.setHint(R.string.edit_label_hint)
        dialogBinding.editText.setText(folder.name)
        dialogBinding.editText.setSelection(folder.name.length)
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.title_rename_folder)
            .setView(dialogBinding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newName = dialogBinding.editText.text.toString().trim()
                if (newName.isNotEmpty() && newName != folder.name) {
                    folder.name = newName
                    HailData.saveFolders()
                    folderDialogTick++
                    updateCurrentList()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun addAppsToFolderDialog(folder: HomeFolder) {
        data class FolderAppCandidate(
            val appInfo: AppInfo,
            val pkg: String,
            val label: String,
            val inFolderTags: Boolean,
            val otherFolders: List<String>
        )

        val folderTags = folder.tagIdList.toSet()
        val tagNamesMap = HailData.tags.associate { it.second to it.first }
        val otherFoldersByPkg = HailData.folders
            .filter { it.id != folder.id }
            .flatMap { other -> other.appPackages.map { pkg -> pkg to other.name } }
            .groupBy({ it.first }, { it.second })

        val candidates = HailData.checkedList
            .filter { it.packageName !in folder.appPackages }
            .distinctBy { it.packageName }
            .map { appInfo ->
                FolderAppCandidate(
                    appInfo = appInfo,
                    pkg = appInfo.packageName,
                    label = appInfo.name.toString(),
                    inFolderTags = appInfo.tagIdList.any { it in folderTags },
                    otherFolders = otherFoldersByPkg[appInfo.packageName].orEmpty()
                )
            }
            .sortedWith(
                compareByDescending<FolderAppCandidate> { it.inFolderTags }
                    .thenByDescending { it.otherFolders.isEmpty() }
                    .thenBy { it.label.lowercase() }
            )

        if (candidates.isEmpty()) {
            HUI.showToast(R.string.folder_no_apps_available)
            return
        }

        val selectedPkgs = mutableStateListOf<String>()
        var queryText by mutableStateOf("")
        val dialogBinding = AppPickerDialog.bindSearchPickerDialog(layoutInflater) { queryText = it }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("${getString(R.string.action_add_apps)} · ${folder.name}")
            .setView(dialogBinding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val added = HailData.addAppsToFolder(folder.id, selectedPkgs)
                if (added > 0) {
                    folderDialogTick++
                    updateCurrentList()
                    HUI.showToast(R.string.msg_added_to_folder, folder.name)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialogBinding.composeContent.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    var onlyFolderTags by remember { mutableStateOf(false) }
                    LaunchedEffect(selectedPkgs.size) {
                        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
                            isEnabled = selectedPkgs.isNotEmpty()
                            text = if (selectedPkgs.isEmpty()) {
                                getString(android.R.string.ok)
                            } else {
                                getString(R.string.action_add_count, selectedPkgs.size)
                            }
                        }
                    }
                    val filtered = remember(candidates, onlyFolderTags, queryText) {
                        val trimmed = queryText.trim()
                        val scopeList = if (onlyFolderTags && folderTags.isNotEmpty()) {
                            candidates.filter { it.inFolderTags }
                        } else {
                            candidates
                        }
                        if (trimmed.isEmpty()) {
                            scopeList
                        } else {
                            scopeList.filter { c -> AppPickerDialog.matchesPickerQuery(c.pkg, c.label, trimmed) }
                        }
                    }
                    val iconSize = remember { resources.getDimensionPixelSize(R.dimen.app_icon_size) }
                    val tagScopeLabel = remember(folderTags, tagNamesMap) {
                        if (folder.tagIdList.size == 1) {
                            tagNamesMap[folder.tagIdList.first()] ?: getString(R.string.folder_tag_apps)
                        } else {
                            getString(R.string.folder_tag_apps)
                        }
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (folderTags.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = !onlyFolderTags,
                                    onClick = { onlyFolderTags = false },
                                    label = { Text(stringResource(R.string.folder_all_hail_apps)) }
                                )
                                FilterChip(
                                    selected = onlyFolderTags,
                                    onClick = { onlyFolderTags = true },
                                    label = { Text(tagScopeLabel) }
                                )
                            }
                        }
                        if (filtered.isEmpty()) {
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
                                    val checked = candidate.pkg in selectedPkgs
                                    val subtitle = if (candidate.otherFolders.isNotEmpty()) {
                                        stringResource(
                                            R.string.folder_in_other_folder,
                                            candidate.otherFolders.joinToString(", ")
                                        )
                                    } else {
                                        candidate.appInfo.tagIdList
                                            .mapNotNull { tagNamesMap[it] }
                                            .joinToString(", ")
                                            .ifEmpty { candidate.pkg }
                                    }
                                    AppPickerDialog.SearchableAppPickerRow(
                                        activity = activity,
                                        appInfo = candidate.appInfo,
                                        title = candidate.label,
                                        subtitle = subtitle,
                                        checked = checked,
                                        iconSizePx = iconSize,
                                        onClick = {
                                            if (checked) selectedPkgs.remove(candidate.pkg)
                                            else selectedPkgs.add(candidate.pkg)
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

    private fun createFolderFromSelectionDialog(apps: List<AppInfo>) {
        if (apps.size < 2) return
        val defaultName = getString(R.string.folder_default_name)
        val dialogBinding = DialogInputBinding.inflate(layoutInflater)
        dialogBinding.inputLayout.setHint(R.string.edit_label_hint)
        dialogBinding.editText.setText(defaultName)
        dialogBinding.editText.selectAll()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.action_create_folder)
            .setView(dialogBinding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val folderName = dialogBinding.editText.text.toString().trim().ifEmpty { defaultName }
                val activeId = tag?.second ?: HailData.activeTagId
                val created = HailData.createFolder(
                    name = folderName,
                    tagId = activeId,
                    appPackages = apps.map { it.packageName }
                )
                deselect()
                HUI.showToast(R.string.msg_folder_created, created.name)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun folderTagDialog(folder: HomeFolder) {
        val checkedItems = BooleanArray(HailData.tags.size) { index ->
            HailData.tags[index].second in folder.tagIdList
        }
        val labels = HailData.tags.map { (name, id) ->
            if (HailData.isTagHiddenFromHome(id)) "$name ${getString(R.string.label_hidden_suffix)}" else name
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.action_tag_set)
            .setMultiChoiceItems(labels, checkedItems) { _, index, isChecked ->
                checkedItems[index] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                folder.tagIdList.clear()
                checkedItems.forEachIndexed { index, checked ->
                    if (checked) folder.tagIdList.add(HailData.tags[index].second)
                }
                if (folder.tagIdList.isEmpty()) {
                    HailData.deleteFolder(folder.id)
                    dismissFolderDialog()
                } else {
                    HailData.saveFolders()
                }
                updateCurrentList()
            }
            .setNeutralButton(R.string.action_tag_add) { _, _ ->
                showTagDialog(emptyList()) { folderTagDialog(folder) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun shortcutTagDialog(shortcut: HomeShortcut) {
        val checkedItems = BooleanArray(HailData.tags.size) { index ->
            HailData.tags[index].second in shortcut.tagIdList
        }
        val labels = HailData.tags.map { (name, id) ->
            if (HailData.isTagHiddenFromHome(id)) "$name ${getString(R.string.label_hidden_suffix)}" else name
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.action_tag_set)
            .setMultiChoiceItems(labels, checkedItems) { _, index, isChecked ->
                checkedItems[index] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                shortcut.tagIdList.clear()
                checkedItems.forEachIndexed { index, checked ->
                    if (checked) shortcut.tagIdList.add(HailData.tags[index].second)
                }
                if (shortcut.tagIdList.isEmpty()) {
                    HailData.removeShortcut(shortcut.id)
                } else {
                    HailData.saveShortcuts()
                }
                updateCurrentList()
            }
            .setNeutralButton(R.string.action_tag_add) { _, _ ->
                showTagDialog(emptyList()) { shortcutTagDialog(shortcut) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun killAppsAsync(targets: List<AppInfo>) {
        if (HailData.killMethod == HailData.KILL_METHOD_NONE) {
            HUI.showToast(R.string.msg_kill_disabled)
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                AppManager.killList(*targets.toTypedArray())
            }
            updateCurrentList()
            when (result) {
                null -> HUI.showToast(R.string.permission_denied)
                else -> HUI.showToast(R.string.msg_killed, result)
            }
        }
    }

    private fun supportingAppsDialog(info: AppInfo) {
        AppPickerDialog.showRelationPicker(
            activity = activity,
            layoutInflater = layoutInflater,
            targetInfo = info,
            title = "${getString(R.string.action_supporting_apps)} · ${info.name}",
            summaryText = getString(R.string.supporting_apps_summary),
            targetList = info.supportingApps
        ) {
            updateCurrentList()
        }
    }

    private fun killOnLaunchDialog(info: AppInfo) {
        AppPickerDialog.showKillOnLaunchPicker(
            activity = activity,
            layoutInflater = layoutInflater,
            triggerPkg = info.packageName,
            triggerLabel = info.name.toString()
        ) {
            updateCurrentList()
            app.setAutoFreezeService()
        }
    }

    private fun freezeMethodDialog(targets: List<AppInfo>) {
        val supported = AppManager.supportedActions()
        val methods = listOf<String?>(null) + supported
        val labels = methods.map { actionLabel(it) }.toTypedArray()
        val current = if (targets.size == 1) methods.indexOf(targets.first().freezeMethod).coerceAtLeast(0) else -1
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.freeze_method)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val chosen = methods[which]
                targets.forEach { it.freezeMethod = chosen }
                HailData.saveApps()
                updateCurrentList()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun tagDialog(info: AppInfo) {
        val checkedItems = BooleanArray(HailData.tags.size) { index ->
            HailData.tags[index].second in info.tagIdList
        }
        val labels = HailData.tags.map { (name, id) ->
            if (HailData.isTagHiddenFromHome(id)) "$name ${getString(R.string.label_hidden_suffix)}" else name
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_set).setMultiChoiceItems(
            labels, checkedItems
        ) { _, index, isChecked ->
            checkedItems[index] = isChecked
        }.setPositiveButton(android.R.string.ok) { _, _ ->
            info.tagIdList.clear()
            checkedItems.forEachIndexed { index, checked ->
                if (checked) info.tagIdList.add(HailData.tags[index].second)
            }
            if (info.tagIdList.isEmpty()) {
                removeCheckedApp(info.packageName, false)
            }
            HailData.saveApps()
            updateCurrentList()
        }.setNeutralButton(R.string.action_tag_add) { _, _ ->
            showTagDialog(listOf(info))
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun deselect(update: Boolean = true) {
        selectedList.clear()
        if (!update) return
        updateCurrentList()
        updateBarTitle()
        updateMultiselectButton()
    }

    private fun onMultiSelect() {
        val supported = AppManager.supportedActions()
        val sheetActions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.action_freeze),
                    icon = Icons.Outlined.AcUnit,
                    highlighted = true,
                    onClick = {
                        setListFrozen(true, selectedList, false)
                        deselect()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_unfreeze),
                    icon = Icons.Outlined.WbSunny,
                    onClick = {
                        setListFrozen(false, selectedList, false)
                        deselect()
                    }
                )
            )
            if (HailData.killMethod != HailData.KILL_METHOD_NONE) {
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_apps),
                        icon = Icons.Outlined.StopCircle,
                        onClick = {
                            val snapshot = selectedList.toList()
                            deselect()
                            killAppsAsync(snapshot)
                        }
                    )
                )
            }
            val allKeepFrozen = selectedList.isNotEmpty() && selectedList.all { it.keepFrozen }
            add(
                SheetAction(
                    title = getString(
                        if (allKeepFrozen) R.string.action_remove_keep_frozen else R.string.action_keep_frozen
                    ),
                    icon = Icons.Outlined.Shield,
                    onClick = {
                        selectedList.forEach { it.keepFrozen = !allKeepFrozen }
                        HailData.saveApps()
                        deselect()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_tag_set),
                    icon = Icons.AutoMirrored.Outlined.Label,
                    onClick = { triStateTagDialog() }
                )
            )
            if (selectedList.distinctBy { it.packageName }.size >= 2) {
                add(
                    SheetAction(
                        title = getString(R.string.action_create_folder),
                        icon = Icons.Outlined.CreateNewFolder,
                        onClick = { createFolderFromSelectionDialog(selectedList.distinctBy { it.packageName }) }
                    )
                )
            }
            if (supported.size > 1) {
                add(
                    SheetAction(
                        title = getString(R.string.freeze_method),
                        icon = Icons.Outlined.Tune,
                        onClick = {
                            val snapshot = selectedList.toList()
                            freezeMethodDialog(snapshot)
                            deselect()
                        }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_add_pin_shortcut),
                    icon = Icons.AutoMirrored.Outlined.Shortcut,
                    onClick = {
                        val snapshot = selectedList.toList()
                        deselect()
                        HShortcuts.pinAppShortcutsSequentially(
                            activity,
                            snapshot.map { it to HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, it.packageName) }
                        ) { pinned, total, _ ->
                            if (pinned > 0) {
                                HUI.showToast(getString(R.string.msg_pinned_batch_result, pinned, total), true)
                            }
                        }
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_export_clipboard),
                    icon = Icons.Outlined.ContentCopy,
                    onClick = {
                        exportToClipboard(selectedList)
                        deselect()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_remove_home),
                    icon = Icons.Outlined.DeleteOutline,
                    destructive = true,
                    onClick = {
                        selectedList.forEach { removeCheckedApp(it.packageName, false) }
                        HailData.saveApps()
                        deselect()
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_unfreeze_remove_home),
                    icon = Icons.Outlined.DeleteSweep,
                    destructive = true,
                    onClick = {
                        setListFrozen(false, selectedList, false)
                        selectedList.forEach {
                            if (!AppManager.isAppFrozen(it.packageName)) removeCheckedApp(it.packageName, false)
                        }
                        HailData.saveApps()
                        deselect()
                    }
                )
            )
        }
        val tabApps = latestVisibleApps
        val allTabSelected = areAllTabAppsSelected(tabApps)
        showAppActionSheet(
            activity = activity,
            title = getString(R.string.msg_selected, selectedList.size.toString()),
            subtitle = tag?.first,
            actions = sheetActions,
            secondaryButton = SheetFooterButton(getString(R.string.action_deselect)) { deselect() },
            primaryButton = SheetFooterButton(
                getString(if (allTabSelected) R.string.action_unselect_all else R.string.action_select_all)
            ) {
                toggleSelectAllInTab(fromLongClick = false)
                if (selectedList.isNotEmpty()) onMultiSelect()
            }
        )
    }

    private fun triStateTagDialog() {
        val initialStates = Array(HailData.tags.size) { index ->
            val tagId = HailData.tags[index].second
            when (selectedList.count { tagId in it.tagIdList }) {
                selectedList.size -> ToggleableState.On
                0 -> ToggleableState.Off
                else -> ToggleableState.Indeterminate
            }
        }
        val states = mutableStateListOf(*initialStates)
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_set).setView(ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { AppTheme { TriStateTagList(initialStates, states) } }
        }).setPositiveButton(android.R.string.ok) { _, _ ->
            selectedList.forEach {
                states.forEachIndexed { index, state ->
                    val tagId = HailData.tags[index].second
                    when (state) {
                        ToggleableState.On -> {
                            if (tagId !in it.tagIdList) it.tagIdList.add(tagId)
                        }

                        ToggleableState.Off -> it.tagIdList.remove(tagId)
                        ToggleableState.Indeterminate -> {}
                    }
                }
                if (it.tagIdList.isEmpty()) removeCheckedApp(it.packageName, false)
            }
            HailData.saveApps()
            deselect()
        }.setNeutralButton(R.string.action_tag_add) { _, _ ->
            showTagDialog(selectedList)
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

    @Composable
    private fun TriStateTagList(initialStates: Array<ToggleableState>, states: MutableList<ToggleableState>) = Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        HailData.tags.forEachIndexed { index, tag ->
            Row(modifier = Modifier.fillMaxWidth().clickable {
                states[index] = if (initialStates[index] == ToggleableState.Indeterminate) when (states[index]) {
                    ToggleableState.On -> ToggleableState.Off
                    ToggleableState.Off -> ToggleableState.Indeterminate
                    ToggleableState.Indeterminate -> ToggleableState.On
                }
                else if (states[index] == ToggleableState.On) ToggleableState.Off
                else ToggleableState.On
            }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TriStateCheckbox(
                    state = states[index],
                    onClick = null,
                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary)
                )
                Spacer(modifier = Modifier.width(24.dp))
                Text(
                    text = if (HailData.isTagHiddenFromHome(tag.second)) {
                        "${tag.first} ${stringResource(R.string.label_hidden_suffix)}"
                    } else {
                        tag.first
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }

    private fun launchApp(packageName: String) {
        val prep = AppManager.prepareForLaunch(packageName)
        if (prep.permissionDenied) {
            HUI.showToast(R.string.permission_denied)
            return
        }
        if (prep.changed) updateCurrentList()
        prep.launchIntent?.let {
            startActivity(it)
        } ?: HUI.showToast(R.string.activity_not_found)
    }

    private fun setListFrozen(
        frozen: Boolean, list: List<AppInfo> = HailData.checkedList, updateList: Boolean = true
    ) {
        if (HailData.workingMode == HailData.MODE_DEFAULT) {
            MaterialAlertDialogBuilder(activity).setMessage(R.string.msg_guide)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        } else if (HailData.workingMode == HailData.MODE_SHIZUKU_HIDE) {
            runCatching { HShizuku.isRoot }.onSuccess {
                if (!it) {
                    MaterialAlertDialogBuilder(activity).setMessage(R.string.shizuku_hide_adb)
                        .setPositiveButton(android.R.string.ok, null).show()
                    return
                }
            }
        }
        val filtered = list.filter { AppManager.isAppFrozen(it.packageName) != frozen }
        when (val result = AppManager.setListFrozen(frozen, *filtered.toTypedArray())) {
            null -> HUI.showToast(R.string.permission_denied)
            else -> {
                if (updateList) updateCurrentList()
                HUI.showToast(
                    if (frozen) R.string.msg_freeze else R.string.msg_unfreeze, result
                )
            }
        }
    }

    private fun showTagDialog(list: List<AppInfo>? = null, onTagCreated: (() -> Unit)? = null) {
        if (list == null) {
            val id = tag?.second ?: HailData.defaultTagId
            (parentFragment as? HomeFragment)?.showEditTagDialog(id)
            return
        }
        val binding = DialogInputBinding.inflate(layoutInflater)
        binding.inputLayout.setHint(R.string.tag)
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_add)
            .setView(binding.root).setPositiveButton(android.R.string.ok) { _, _ ->
                val tagName = binding.editText.text.toString().trim()
                if (tagName.isEmpty()) {
                    HUI.showToast(R.string.msg_tag_empty)
                    return@setPositiveButton
                }
                if (HailData.tags.any { it.first == tagName }) {
                    HUI.showToast(R.string.msg_tag_exists)
                    return@setPositiveButton
                }
                val tagId = HailData.generateUniqueTagId(tagName)
                HailData.tags.add(tagName to tagId)
                HailData.saveTags()
                (parentFragment as? HomeFragment)?.syncTags()
                when {
                    onTagCreated != null -> onTagCreated()
                    list == selectedList -> triStateTagDialog()
                    list.isNotEmpty() -> tagDialog(list.first())
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun exportToClipboard(list: List<AppInfo>) {
        if (list.isEmpty()) return
        HUI.copyText(if (list.size > 1) JSONArray().run {
            list.forEach { put(it.packageName) }
            toString()
        } else list[0].packageName)
        HUI.showToast(
            R.string.msg_exported, if (list.size > 1) list.size.toString() else list[0].name
        )
    }

    private fun importFromClipboard() = runCatching {
        val str = HUI.pasteText() ?: throw IllegalArgumentException()
        val json = if (str.contains('[')) JSONArray(
            str.substring(
                str.indexOf('[')..str.indexOf(']', str.indexOf('['))
            )
        )
        else JSONArray().put(str)
        var i = 0
        for (index in 0 until json.length()) {
            val pkg = json.getString(index)
            if (HPackages.getApplicationInfoOrNull(pkg) != null && !HailData.isChecked(pkg)) {
                HailData.addCheckedApp(pkg, tag?.second ?: HailData.activeTagId, false)
                i++
            }
        }
        if (i > 0) {
            HailData.saveApps()
            updateCurrentList()
        }
        HUI.showToast(getString(R.string.msg_imported, i.toString()))
    }

    private suspend fun importFrozenApp() = withContext(Dispatchers.IO) {
        HPackages.getInstalledApplications().map { it.packageName }
            .filter { AppManager.isAppFrozen(it) && !HailData.isChecked(it) }
            .onEach { HailData.addCheckedApp(it, tag?.second ?: HailData.activeTagId, false) }.size
    }

    private fun removeCheckedApp(packageName: String, saveApps: Boolean = true) {
        HailData.removeCheckedApp(packageName, saveApps)
        if (saveApps) updateCurrentList()
    }

    private fun toggleMultiselectMode() {
        multiselect = !multiselect
        if (multiselect) {
            updateBarTitle()
            updateMultiselectButton()
            HUI.showToast(R.string.tap_to_select)
        } else deselect()
    }

    private fun toggleSelectAllInTab(fromLongClick: Boolean) {
        val tabApps = latestVisibleApps
        if (tabApps.isEmpty()) return
        if (areAllTabAppsSelected(tabApps)) {
            val tabSet = tabApps.toSet()
            selectedList.removeAll { it in tabSet }
        } else {
            multiselect = true
            selectedList.addAll(tabApps.filterNot { it in selectedList })
        }
        updateCurrentList()
        updateBarTitle()
        updateMultiselectButton(tabApps)
        if (fromLongClick) {
            HUI.showToast(getString(R.string.msg_selected, selectedList.size.toString()))
        }
    }

    private fun updateMultiselectButton(apps: List<AppInfo> = latestVisibleApps) {
        if (!isResumed || view == null) return
        val toolbar = activity.findViewById<View>(R.id.toolbar) ?: return
        val allSelected = multiselect && areAllTabAppsSelected(apps)
        val iconRes = if (allSelected) R.drawable.ic_outline_deselect else R.drawable.ic_outline_select_all
        val tint = MaterialColors.getColor(
            toolbar,
            if (multiselect) androidx.appcompat.R.attr.colorPrimary else com.google.android.material.R.attr.colorOnSurface
        )
        val label = getString(
            when {
                allSelected -> R.string.action_unselect_all
                multiselect -> R.string.action_select_all
                else -> R.string.tap_to_select
            }
        )
        multiselectMenuItem?.apply {
            setIcon(iconRes)
            icon?.setTint(tint)
            title = label
        }
        multiselectButton?.apply {
            setImageResource(iconRes)
            ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(tint))
            contentDescription = label
        }
    }

    override fun onPrepareMenu(menu: Menu) {
        super.onPrepareMenu(menu)
        menu.findItem(R.id.home_filter_frozen).isChecked = HailData.homeFilterFrozen
        menu.findItem(R.id.home_filter_unfrozen).isChecked = HailData.homeFilterUnfrozen
        menu.findItem(R.id.home_filter_whitelisted).isChecked = HailData.homeFilterWhitelistedOnly
        menu.findItem(
            when (HailData.homeSortBy) {
                HailData.SORT_INSTALL -> R.id.home_sort_install
                HailData.SORT_UPDATE -> R.id.home_sort_update
                HailData.SORT_STATE -> R.id.home_sort_state
                else -> R.id.home_sort_name
            }
        ).isChecked = true
        menu.findItem(R.id.action_keep_tag_frozen)?.let { item ->
            val currentTagId = tag?.second ?: HailData.activeTagId
            item.isChecked = HailData.isTagKeepFrozen(currentTagId)
        }
        updateMultiselectButton()
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_multiselect -> toggleMultiselectMode()

            R.id.home_filter_frozen -> toggleHomeFilter(HailData.HOME_FILTER_FROZEN, item)
            R.id.home_filter_unfrozen -> toggleHomeFilter(HailData.HOME_FILTER_UNFROZEN, item)
            R.id.home_filter_whitelisted -> toggleHomeFilter(HailData.HOME_FILTER_WHITELISTED_ONLY, item)
            R.id.home_sort_name -> changeHomeSort(HailData.SORT_NAME, item)
            R.id.home_sort_install -> changeHomeSort(HailData.SORT_INSTALL, item)
            R.id.home_sort_update -> changeHomeSort(HailData.SORT_UPDATE, item)
            R.id.home_sort_state -> changeHomeSort(HailData.SORT_STATE, item)
            R.id.action_add_shortcuts -> openAddShortcuts()
            R.id.action_manage_tags -> (parentFragment as? HomeFragment)?.showManageTagsDialog()
            R.id.action_keep_tag_frozen -> toggleCurrentTagKeepFrozen(item)
            R.id.action_pin_tag_apps -> HShortcuts.showAddTagToHomeDialog(
                activity,
                tag?.second ?: HailData.defaultTagId
            )

            R.id.action_freeze_current -> setListFrozen(
                true,
                visibleHomeApps().filterNot { it.whitelisted }
            )

            R.id.action_unfreeze_current -> setListFrozen(
                false,
                visibleHomeApps().filterNot { it.effectiveKeepFrozen }
            )
            R.id.action_freeze_all -> setListFrozen(true)
            R.id.action_unfreeze_all -> setListFrozen(false, HailData.checkedList.filterNot { it.effectiveKeepFrozen })
            R.id.action_freeze_non_whitelisted -> setListFrozen(true, HailData.checkedList.filterNot { it.whitelisted })

            R.id.action_import_clipboard -> importFromClipboard()
            R.id.action_import_frozen -> lifecycleScope.launch {
                val size = importFrozenApp()
                if (size > 0) {
                    HailData.saveApps()
                    updateCurrentList()
                }
                HUI.showToast(getString(R.string.msg_imported, size.toString()))
            }

            R.id.action_export_current -> exportToClipboard(visibleHomeApps())
            R.id.action_export_all -> exportToClipboard(HailData.checkedList)
        }
        return false
    }

    private fun toggleCurrentTagKeepFrozen(item: MenuItem) {
        val activeTag = tag ?: return
        val newState = !HailData.isTagKeepFrozen(activeTag.second)
        HailData.setTagKeepFrozen(activeTag.second, newState)
        item.isChecked = newState
        (parentFragment as? HomeFragment)?.refreshTabIndicators()
        updateCurrentList()
    }

    private fun toggleHomeFilter(key: String, item: MenuItem) {
        item.isChecked = !item.isChecked
        HailData.changeHomeFilter(key, item.isChecked)
        updateCurrentList()
    }

    private fun changeHomeSort(sort: String, item: MenuItem) {
        item.isChecked = true
        HailData.changeHomeSort(sort)
        updateCurrentList()
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_home, menu)
        val searchView = menu.findItem(R.id.action_search).actionView as SearchView
        if (HailData.nineKeySearch) {
            val editText = searchView.findViewById<EditText>(androidx.appcompat.R.id.search_src_text)
            editText.inputType = InputType.TYPE_CLASS_PHONE
        }
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            private var inited = false
            override fun onQueryTextChange(newText: String): Boolean {
                if (inited) {
                    query = newText
                    (parentFragment as? HomeFragment)?.updateTabsVisibility(query.isNotEmpty())
                    updateCurrentList()
                } else inited = true
                return true
            }

            override fun onQueryTextSubmit(query: String): Boolean = true
        })
        multiselectMenuItem = menu.findItem(R.id.action_multiselect)
        multiselectButton = multiselectMenuItem?.actionView?.findViewById<ImageButton>(R.id.btn_multiselect)?.apply {
            setOnClickListener { toggleMultiselectMode() }
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                toggleSelectAllInTab(fromLongClick = true)
                true
            }
        }
        menu.findItem(R.id.action_keep_tag_frozen)?.let { item ->
            val currentTagId = tag?.second ?: HailData.activeTagId
            item.isChecked = HailData.isTagKeepFrozen(currentTagId)
        }
        updateMultiselectButton()
    }

    override fun onDestroyView() {
        multiselectButton?.setOnClickListener(null)
        multiselectButton?.setOnLongClickListener(null)
        multiselectButton = null
        multiselectMenuItem = null
        latestVisibleApps = emptyList()
        dragHelper?.reset()
        dragHelper = null
        dismissFolderDialog()
        activity.fab.setOnClickListener(null)
        activity.fab.setOnLongClickListener(null)
        _binding?.recyclerView?.adapter = null
        pagerAdapter.onDestroy()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TAG_ID = "tag_id"

        fun newInstance(tagId: Int) = PagerFragment().apply {
            arguments = bundleOf(ARG_TAG_ID to tagId)
        }
    }
}