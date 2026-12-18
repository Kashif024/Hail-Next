package com.hailnext.app.ui.apps

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.CompoundButton
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.*
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.databinding.FragmentAppsBinding
import com.hailnext.app.extensions.*
import com.hailnext.app.ui.main.AppPickerDialog
import com.hailnext.app.ui.main.MainFragment
import com.hailnext.app.ui.main.SheetAction
import com.hailnext.app.ui.main.showAppActionSheet
import com.hailnext.app.utils.HFiles
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.HPolicy
import com.hailnext.app.utils.HUI
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream

class AppsFragment : MainFragment(), AppsAdapter.OnItemClickListener, AppsAdapter.OnItemLongClickListener,
    AppsAdapter.OnItemCheckedChangeListener {

    private val model: AppsViewModel by viewModels()

    private var _binding: FragmentAppsBinding? = null
    private val binding get() = _binding!!
    private lateinit var appsAdapter: AppsAdapter

    // Prevent the same data from being filtered twice in `onCreateView`
    private var lastAppsHash: Int = 0
    private lateinit var lastQuery: String
    private val isAppsChanged get() = model.apps.value.hashCode() != lastAppsHash
    private val isQueryChanged get() = model.query.value != lastQuery
    private var syncingSearch = false

    private var exportApkPkg: String? = null
    private val exportApk =
        registerForActivityResult(CreateDocument("application/vnd.android.package-archive")) { uri ->
            val exportApkPkg = exportApkPkg
            this.exportApkPkg = null
            if (exportApkPkg == null || uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val applicationInfo = HPackages.getApplicationInfoOrNull(exportApkPkg) ?: return@launch
                val dialog =
                    MaterialAlertDialogBuilder(activity).setView(R.layout.dialog_progress).setCancelable(false).show()
                runCatching {
                    withContext(Dispatchers.IO) {
                        FileInputStream(applicationInfo.sourceDir).use { source ->
                            activity.contentResolver.openOutputStream(uri, "rwt").use { target ->
                                if (target == null) return@withContext
                                HFiles.copy(source, target)
                            }
                        }
                    }
                }.onSuccess {
                    HUI.showToast(R.string.msg_extract_apk, uri.toString())
                }.onFailure {
                    HUI.showToast(R.string.operation_failed, it.localizedMessage ?: "Unknown", true)
                }
                dialog.dismiss()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppsBinding.inflate(inflater, container, false)
        appsAdapter = AppsAdapter().apply {
            onItemClickListener = this@AppsFragment
            onItemLongClickListener = this@AppsFragment
            onItemCheckedChangeListener = this@AppsFragment
        }
        binding.appsHeader.applyDefaultInsetter { paddingRelative(isRtl, start = !isLandscape, end = true) }
        setupSearchAndChips()

        binding.refresh.apply {
            setOnRefreshListener { updateAppList() }
            applyDefaultInsetter { marginRelative(isRtl, start = !isLandscape, end = true) }
        }
        binding.recyclerView.apply {
            activity.appbar.setLiftOnScrollTargetView(this)
            layoutManager = GridLayoutManager(activity, resources.getInteger(R.integer.apps_span))
            adapter = appsAdapter
            applyDefaultInsetter { paddingRelative(isRtl, bottom = isLandscape) }
        }

        model.isRefreshing.observe(viewLifecycleOwner) {
            binding.refresh.isRefreshing = it
        }
        model.apps.apply {
            lastAppsHash = value.hashCode()
            observe(viewLifecycleOwner) {
                if (isAppsChanged) updateDisplayAppList()
                lastAppsHash = it.hashCode()
            }
        }
        model.query.apply {
            lastQuery = value ?: ""
            observe(viewLifecycleOwner) {
                if (isQueryChanged) updateDisplayAppList()
                lastQuery = it
            }
        }
        model.displayApps.observe(viewLifecycleOwner) {
            appsAdapter.submitList(it)
        }

        return binding.root
    }

    override fun onResume() {
        super.onResume()
        updateTargetTagLabel()
        syncFilterChips()
        appsAdapter.syncVisualPrefs()
    }

    private fun setupSearchAndChips() {
        syncingSearch = true
        binding.searchInput.apply {
            if (HailData.nineKeySearch) inputType = InputType.TYPE_CLASS_PHONE
            val existing = model.query.value ?: ""
            setText(existing)
            setSelection(existing.length)
            binding.searchClear.isVisible = existing.isNotEmpty()
            doAfterTextChanged { editable ->
                val text = editable?.toString() ?: ""
                binding.searchClear.isVisible = text.isNotEmpty()
                if (!syncingSearch) {
                    model.postQuery(text, if (text.isEmpty()) 0L else 250L)
                }
            }
        }
        syncingSearch = false

        binding.searchClear.setOnClickListener {
            binding.searchInput.setText("")
            model.postQuery("", 0L)
        }

        syncFilterChips()

        binding.chipUser.setOnClickListener {
            HailData.changeAppsFilter(HailData.FILTER_USER_APPS, true)
            HailData.changeAppsFilter(HailData.FILTER_SYSTEM_APPS, false)
            syncFilterChips()
            updateDisplayAppList()
        }
        binding.chipSystem.setOnClickListener {
            if (HailData.filterSystemApps) {
                HailData.changeAppsFilter(HailData.FILTER_SYSTEM_APPS, false)
                HailData.changeAppsFilter(HailData.FILTER_USER_APPS, true)
                syncFilterChips()
                updateDisplayAppList()
            } else {
                syncFilterChips()
                MaterialAlertDialogBuilder(activity).setMessage(R.string.freeze_system_app)
                    .setPositiveButton(R.string.action_continue) { _, _ ->
                        HailData.changeAppsFilter(HailData.FILTER_SYSTEM_APPS, true)
                        HailData.changeAppsFilter(HailData.FILTER_USER_APPS, false)
                        syncFilterChips()
                        updateDisplayAppList()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
        }
        binding.chipFrozen.setOnClickListener {
            HailData.changeAppsFilter(HailData.FILTER_FROZEN_APPS, !HailData.filterFrozenApps)
            syncFilterChips()
            updateDisplayAppList()
        }
        binding.chipActive.setOnClickListener {
            HailData.changeAppsFilter(HailData.FILTER_UNFROZEN_APPS, !HailData.filterUnfrozenApps)
            syncFilterChips()
            updateDisplayAppList()
        }
        binding.chipSort.setOnClickListener {
            val keys = arrayOf(HailData.SORT_NAME, HailData.SORT_INSTALL, HailData.SORT_UPDATE)
            val labels = arrayOf(
                getString(R.string.sort_name),
                getString(R.string.sort_install),
                getString(R.string.sort_update)
            )
            val currentIdx = keys.indexOf(HailData.sortBy).coerceAtLeast(0)
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.sort_by)
                .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                    HailData.changeAppsSort(keys[which])
                    syncFilterChips()
                    updateDisplayAppList()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun syncFilterChips() {
        binding.chipUser.isChecked = HailData.filterUserApps
        binding.chipSystem.isChecked = HailData.filterSystemApps
        binding.chipFrozen.isChecked = HailData.filterFrozenApps
        binding.chipActive.isChecked = HailData.filterUnfrozenApps
        binding.chipSort.text = when (HailData.sortBy) {
            HailData.SORT_INSTALL -> getString(R.string.sort_install)
            HailData.SORT_UPDATE -> getString(R.string.sort_update)
            else -> getString(R.string.sort_name)
        }
    }

    private fun updateTargetTagLabel() {
        val activeName = HailData.tags.find { it.second == HailData.activeTagId }?.first
            ?: HailData.visibleHomeTags.firstOrNull()?.first
            ?: getString(R.string.label_default)
        binding.appsTargetTag.text = getString(R.string.adding_to_tag, activeName)
    }

    override fun onItemClick(info: ApplicationInfo, position: Int) {
        openAppActionSheet(info, position)
    }

    override fun onItemLongClick(info: ApplicationInfo, position: Int): Boolean {
        openAppActionSheet(info, position)
        return true
    }

    private fun openAppActionSheet(info: ApplicationInfo, position: Int) {
        val pkg = info.packageName
        val name = info.loadLabel(app.packageManager)
        val frozen = AppManager.isAppFrozen(pkg)
        val uninstalled = HPackages.isAppUninstalled(pkg)
        val statusText = when {
            uninstalled -> getString(R.string.state_uninstalled)
            frozen -> getString(R.string.label_frozen)
            else -> getString(R.string.label_active)
        }
        val assigned = HailData.getAppInfo(pkg)?.tagIdList?.mapNotNull { id ->
            HailData.tags.find { it.second == id }?.first
        }.orEmpty()

        val actions = buildList {
            add(
                SheetAction(
                    title = getString(R.string.action_tag_set),
                    icon = Icons.AutoMirrored.Outlined.Label,
                    trailingText = assigned.joinToString(", ").ifEmpty { null },
                    highlighted = true,
                    onClick = { showTagSetDialog(pkg, position) }
                )
            )
            if (!uninstalled && pkg != app.packageName && HailData.killMethod != HailData.KILL_METHOD_NONE) {
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_app),
                        icon = Icons.Outlined.StopCircle,
                        onClick = {
                            lifecycleScope.launch {
                                val killed = withContext(Dispatchers.IO) { AppManager.killApp(pkg) }
                                HUI.showToast(
                                    if (killed) getString(R.string.msg_killed, name)
                                    else getString(R.string.permission_denied)
                                )
                            }
                        }
                    )
                )
            }
            if (pkg != app.packageName) {
                val launchTargets = HailData.getKillOnLaunchTargets(pkg)
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_on_launch),
                        icon = Icons.Outlined.Cancel,
                        trailingText = launchTargets.takeIf { it.isNotEmpty() }?.size?.toString(),
                        onClick = {
                            AppPickerDialog.showKillOnLaunchPicker(
                                activity = activity,
                                layoutInflater = layoutInflater,
                                triggerPkg = pkg,
                                triggerLabel = name.toString()
                            ) {
                                app.setAutoFreezeService()
                            }
                        }
                    )
                )
                val bootKillEnabled = HailData.isKillOnBoot(pkg)
                add(
                    SheetAction(
                        title = getString(R.string.action_kill_on_boot),
                        icon = Icons.Outlined.RestartAlt,
                        trailingText = if (bootKillEnabled) getString(R.string.label_enabled) else null,
                        onClick = { HailData.setKillOnBoot(pkg, !bootKillEnabled) }
                    )
                )
            }
            add(
                SheetAction(
                    title = getString(R.string.action_details),
                    icon = Icons.Outlined.Info,
                    onClick = {
                        HUI.startActivity(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, HPackages.packageUri(pkg))
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_export_clipboard),
                    icon = Icons.Outlined.ContentCopy,
                    onClick = {
                        HUI.copyText(pkg)
                        HUI.showToast(R.string.msg_text_copied, pkg)
                    }
                )
            )
            add(
                SheetAction(
                    title = getString(R.string.action_extract_apk),
                    icon = Icons.Outlined.SaveAlt,
                    onClick = { extractApk(pkg) }
                )
            )
            if (uninstalled) {
                add(
                    SheetAction(
                        title = getString(R.string.action_reinstall),
                        icon = Icons.Outlined.RestoreFromTrash,
                        onClick = {
                            if (AppManager.reinstallApp(pkg)) updateAppList()
                            else HUI.showToast(R.string.operation_failed, name)
                        }
                    )
                )
            } else {
                add(
                    SheetAction(
                        title = getString(R.string.action_uninstall),
                        icon = Icons.Outlined.DeleteOutline,
                        destructive = true,
                        onClick = { uninstallApp(name, pkg) }
                    )
                )
            }
        }

        showAppActionSheet(
            activity = activity,
            title = name.toString(),
            subtitle = pkg,
            statusLabel = statusText,
            statusHighlighted = !frozen && !uninstalled,
            appInfo = info,
            grayscaleIcon = HailData.grayscaleIcon && frozen,
            actions = actions
        )
    }

    private fun showTagSetDialog(pkg: String, adapterPosition: Int) {
        val checkedInfo = HailData.getAppInfo(pkg)
        val checkedItems = BooleanArray(HailData.tags.size) { index ->
            val tagId = HailData.tags[index].second
            checkedInfo?.tagIdList?.contains(tagId) ?: (tagId == HailData.activeTagId)
        }
        val labels = HailData.tags.map { (name, id) ->
            if (HailData.isTagHiddenFromHome(id)) "$name ${getString(R.string.label_hidden_suffix)}" else name
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_set)
            .setMultiChoiceItems(labels, checkedItems) { _, index, isChecked ->
                checkedItems[index] = isChecked
            }.setPositiveButton(android.R.string.ok) { _, _ ->
                val tagIds = HailData.tags.mapIndexedNotNull { index, (_, id) ->
                    if (checkedItems[index]) id else null
                }
                if (tagIds.isEmpty()) {
                    HailData.removeCheckedApp(pkg)
                } else if (checkedInfo != null) {
                    checkedInfo.tagIdList.clear()
                    checkedInfo.tagIdList.addAll(tagIds)
                    HailData.saveApps()
                } else {
                    HailData.addCheckedApp(pkg, tagIds.first(), false)
                    HailData.getAppInfo(pkg)?.let { added ->
                        added.tagIdList.clear()
                        added.tagIdList.addAll(tagIds)
                    }
                    HailData.saveApps()
                }
                if (adapterPosition >= 0) appsAdapter.notifyItemChanged(adapterPosition)
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun extractApk(pkg: String) {
        exportApkPkg = pkg
        exportApk.launch(HPackages.getUnhiddenPackageInfoOrNull(pkg)?.exportFileName ?: pkg)
    }

    private fun uninstallApp(name: CharSequence, pkg: String) {
        when {
            HPackages.isAppUninstalled(pkg) -> HUI.showToast(R.string.app_not_installed)

            pkg == app.packageName -> {
                when {
                    HPolicy.isDeviceOwnerActive -> activity.ownerRemoveDialog()
                    HPolicy.isProfileOwner -> HPolicy.removeProfileOwner()
                    HPolicy.isAdminActive -> HPolicy.removeActiveAdmin()
                    else -> showUninstallDialog(name, pkg)
                }
            }

            HailData.workingMode == HailData.MODE_DEFAULT -> AppManager.uninstallApp(pkg)
            else -> showUninstallDialog(name, pkg)
        }
    }

    private fun showUninstallDialog(name: CharSequence, pkg: String) {
        MaterialAlertDialogBuilder(activity).setTitle(name).setMessage(R.string.msg_uninstall)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (AppManager.uninstallApp(pkg)) {
                    if (HailData.removeUninstalledApps && HPackages.isPackageTrulyUninstalled(pkg)) {
                        HailData.removeUninstalledPackages(setOf(pkg))
                    }
                    updateAppList()
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    override fun onItemCheckedChange(
        buttonView: CompoundButton, isChecked: Boolean, packageName: String
    ) {
        if (isChecked) HailData.addCheckedApp(packageName)
        else HailData.removeCheckedApp(packageName)
        buttonView.isChecked = HailData.isChecked(packageName)
    }

    private fun updateAppList() = model.updateAppList()
    private fun updateDisplayAppList() = model.updateDisplayAppList()

    override fun onDestroyView() {
        _binding?.recyclerView?.adapter = null
        appsAdapter.onDestroy()
        super.onDestroyView()
        _binding = null
    }
}