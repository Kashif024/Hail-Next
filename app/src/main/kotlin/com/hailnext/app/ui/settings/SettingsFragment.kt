package com.hailnext.app.ui.settings

import android.Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE
import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailApi
import com.hailnext.app.app.HailData
import com.hailnext.app.databinding.DialogInputBinding
import com.hailnext.app.services.AutoFreezeService
import com.hailnext.app.ui.home.TagManager
import com.hailnext.app.ui.main.AppPickerDialog
import com.hailnext.app.ui.main.MainActivity
import com.hailnext.app.ui.main.MainFragment
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.*
import com.hailnext.app.widget.HailAppWidgetProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textview.MaterialTextView
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.compose.preference.*
import rikka.shizuku.Shizuku
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsFragment : MainFragment(), MenuProvider {
    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri ?: return@registerForActivityResult
            lifecycleScope.launch {
                runCatching {
                    val payload = HailData.exportBackupJson()
                    withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openOutputStream(uri, "rwt")?.bufferedWriter()?.use {
                            it.write(payload)
                        } ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    HUI.showToast(R.string.msg_exported, uri.lastPathSegment ?: "backup.json")
                }.onFailure {
                    HLog.e(it)
                    HUI.showToast(R.string.operation_failed, it.localizedMessage ?: "Unknown", true)
                }
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri ?: return@registerForActivityResult
            lifecycleScope.launch {
                runCatching {
                    val text = withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                            it.readText()
                        } ?: error("Unable to open input stream")
                    }
                    HailData.importBackupJson(text).also {
                        HailAppWidgetProvider.updateWidgets(app)
                    }
                }.onSuccess { res ->
                    HUI.showToast(
                        getString(R.string.msg_backup_imported, res.appCount, res.tagCount),
                        true
                    )
                    if (res.settingsRestored) {
                        requireActivity().recreate()
                    }
                }.onFailure {
                    HLog.e(it)
                    HUI.showToast(R.string.operation_failed, it.localizedMessage ?: "Unknown", true)
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val menuHost = requireActivity() as MenuHost
        menuHost.addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    ProvidePreferenceLocals {
                        SettingsScreen()
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val workingModeState = rememberPreferenceState(HailData.WORKING_MODE, HailData.MODE_DEFAULT)
        val killMethodState = rememberPreferenceState(HailData.KILL_METHOD, HailData.KILL_METHOD_AUTO)
        val hideHomeLabels = rememberPreferenceState(HailData.HIDE_HOME_LABELS, false)
        val autoFreezeAfterLock = rememberPreferenceState(HailData.AUTO_FREEZE_AFTER_LOCK, false)
        val autoFreezeOnExit = rememberPreferenceState(HailData.AUTO_FREEZE_ON_EXIT, false)
        var statusTick by remember { mutableIntStateOf(0) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) statusTick++
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            listPreference(
                rememberState = { workingModeState },
                onValueChange = { state, mode ->
                    onWorkingModeChange(state, mode) { statusTick++ }.also { statusTick++ }
                },
                values = HailData.WORKING_MODE_VALUES,
                entriesId = R.array.working_mode_entries,
                titleId = R.string.working_mode,
                icon = Icons.Outlined.Adb,
                type = ListPreferenceType.ALERT_DIALOG
            )
            item(key = "working_mode_status") {
                WorkingModeStatusCard(
                    workingMode = workingModeState.value,
                    refreshTick = statusTick,
                    onRefresh = { statusTick++ },
                    onReauthorize = {
                        onWorkingModeChange(workingModeState, workingModeState.value) { statusTick++ }
                        statusTick++
                    }
                )
            }
            horizontalDivider()
            preferenceCategory(key = "kill_secondary", title = { Text(text = stringResource(R.string.title_kill_secondary)) })
            listPreference(
                rememberState = { killMethodState },
                onValueChange = { state, method ->
                    onKillMethodChange(state, method) { statusTick++ }.also { statusTick++ }
                },
                values = HailData.KILL_METHOD_VALUES,
                entriesId = R.array.kill_method_entries,
                titleId = R.string.kill_method,
                icon = Icons.Outlined.StopCircle,
                type = ListPreferenceType.ALERT_DIALOG
            )
            item(key = "kill_method_status") {
                KillMethodStatusCard(
                    killMethod = killMethodState.value,
                    refreshTick = statusTick,
                    onRefresh = { statusTick++ },
                    onReauthorize = {
                        onKillMethodChange(killMethodState, killMethodState.value) { statusTick++ }
                        statusTick++
                    }
                )
            }
            if (HTarget.P) {
                switchPreference(
                    key = HailData.KILL_RESTRICT_BACKGROUND,
                    defaultValue = true,
                    enabled = killMethodState.value != HailData.KILL_METHOD_NONE &&
                        killMethodState.value != HailData.KILL_METHOD_DHIZUKU,
                    titleId = R.string.kill_restrict_background,
                    summaryId = R.string.kill_restrict_background_summary,
                    icon = Icons.Outlined.AppBlocking
                )
            }
            preference(
                key = "kill_on_launch_rules",
                title = { Text(text = stringResource(R.string.action_kill_on_launch)) },
                summary = {
                    val count = remember(statusTick) {
                        HailData.getAllKillOnLaunchRules().size
                    }
                    Text(
                        text = if (count == 0) {
                            stringResource(R.string.kill_on_launch_rules_empty)
                        } else {
                            resources.getQuantityString(R.plurals.tag_app_count, count, count)
                        }
                    )
                },
                icon = { Icon(imageVector = Icons.Outlined.Cancel, contentDescription = null) },
                onClick = { showKillOnLaunchRulesDialog { statusTick++ } }
            )
            preference(
                key = "kill_on_boot_apps",
                title = { Text(text = stringResource(R.string.kill_on_boot_apps)) },
                summary = {
                    val count = remember(statusTick) {
                        HailData.getKillOnBootPackages().size
                    }
                    Text(
                        text = if (count == 0) {
                            stringResource(R.string.kill_on_boot_none)
                        } else {
                            resources.getQuantityString(R.plurals.tag_app_count, count, count)
                        }
                    )
                },
                icon = { Icon(imageVector = Icons.Outlined.RestartAlt, contentDescription = null) },
                onClick = {
                    AppPickerDialog.showKillOnBootPicker(
                        activity = requireActivity(),
                        layoutInflater = layoutInflater
                    ) { statusTick++ }
                }
            )
            switchPreference(
                key = HailData.KILL_ON_EXTERNAL_LAUNCH,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value && !HSystem.checkOpUsageStats(requireContext())) {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else {
                        if (value) ensureNotificationPermission()
                        app.setAutoFreezeService(killOnExternalLaunch = value)
                        statusTick++
                        true
                    }
                },
                titleId = R.string.kill_on_external_launch,
                summaryId = R.string.kill_on_external_launch_summary,
                icon = Icons.AutoMirrored.Outlined.ExitToApp
            )
            horizontalDivider()
            switchPreference(
                key = HailData.BIOMETRIC_LOGIN,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value) resetDynamicShortcuts()
                    true
                },
                titleId = R.string.action_biometric,
                icon = Icons.Outlined.Fingerprint
            )
            switchPreference(
                key = HailData.REMOVE_UNINSTALLED_APPS,
                defaultValue = false,
                onValueChange = { _, value ->
                    app.setPackageRemovedReceiverEnabled(value)
                    if (value && HailData.pruneUninstalledApps(force = true)) {
                        app.setAutoFreezeService()
                    }
                    AutoFreezeService.instanceOrNull?.updatePackageReceiverRegistration(value)
                    true
                },
                titleId = R.string.remove_uninstalled_apps,
                summaryId = R.string.remove_uninstalled_apps_summary,
                icon = Icons.Outlined.DeleteSweep
            )
            horizontalDivider()
            preferenceCategory(key = "customize", title = { Text(text = stringResource(R.string.title_customize)) })
            listPreference(
                key = HailData.APP_THEME,
                defaultValue = HailData.FOLLOW_SYSTEM,
                onValueChange = { _, value ->
                    app.setAppTheme(value)
                    true
                },
                values = HailData.APP_THEME_VALUES,
                entriesId = R.array.app_theme_entries,
                titleId = R.string.app_theme,
                icon = Icons.Outlined.DarkMode
            )
            switchPreference(
                key = HailData.OLED_DARK,
                defaultValue = false,
                onValueChange = { state, value ->
                    state.value = value
                    activity.recreate()
                    false
                },
                titleId = R.string.oled_dark,
                summaryId = R.string.oled_dark_summary,
                icon = Icons.Outlined.Contrast
            )
            if (HTarget.S) {
                switchPreference(
                    key = HailData.DYNAMIC_COLOR,
                    defaultValue = true,
                    onValueChange = { state, value ->
                        state.value = value
                        activity.recreate()
                        false
                    },
                    titleId = R.string.dynamic_color,
                    summaryId = R.string.dynamic_color_summary,
                    icon = Icons.Outlined.ColorLens
                )
            }
            preference(
                key = "manage_home_tags",
                title = { Text(text = stringResource(R.string.manage_home_tags)) },
                summary = {
                    val visibleCount = remember(statusTick) { HailData.visibleHomeTags.size }
                    val hiddenCount = remember(statusTick) { HailData.hiddenHomeTagIds.size }
                    Text(text = stringResource(R.string.summary_home_tags_visible, visibleCount, hiddenCount))
                },
                icon = { Icon(imageVector = Icons.Outlined.Visibility, contentDescription = null) },
                onClick = {
                    TagManager.showManageTagsDialog(activity, layoutInflater) {
                        statusTick++
                    }
                }
            )
            listPreference(
                key = HailData.ICON_PACK,
                defaultValue = HailData.ACTION_NONE,
                onValueChange = { _, _ ->
                    AppIconCache.clear()
                    true
                },
                values = listOf(HailData.ACTION_NONE) + IconPack.getInstalledIconPacks(app).map { it.packageName },
                titleId = R.string.icon_pack,
                icon = Icons.Outlined.Palette,
                summary = { iconPackName(it) },
                valueToText = ::iconPackName
            )
            switchPreference(
                key = HailData.GRAYSCALE_ICON,
                defaultValue = true,
                titleId = R.string.grayscale_icon,
                icon = Icons.Outlined.FilterBAndW
            )
            sliderPreference(
                key = HailData.FROZEN_ICON_ALPHA,
                defaultValue = 70f,
                title = { Text(text = stringResource(R.string.frozen_icon_opacity)) },
                valueRange = 20f..100f,
                valueSteps = 15,
                icon = { Icon(imageVector = Icons.Outlined.Opacity, contentDescription = null) },
                valueText = { Text(text = "%.0f%%".format(it)) },
            )
            switchPreference(
                key = HailData.COMPACT_ICON,
                defaultValue = false,
                titleId = R.string.compact_icon,
                icon = Icons.Outlined.Apps
            )
            switchPreference(
                key = HailData.SYNTHESIZE_ADAPTIVE_ICONS,
                defaultValue = false,
                titleId = R.string.synthesize_adaptive_icons,
                icon = Icons.Outlined.Layers
            )
            sliderPreference(
                key = HailData.HOME_ICON_SIZE,
                defaultValue = 56f,
                title = { Text(text = stringResource(R.string.home_icon_size)) },
                valueRange = 36f..72f,
                valueSteps = 17,
                icon = { Icon(imageVector = Icons.Outlined.PhotoSizeSelectLarge, contentDescription = null) },
                valueText = { Text(text = "%.0f dp".format(it)) },
            )
            switchPreference(
                rememberState = { hideHomeLabels },
                titleId = R.string.hide_home_labels,
                summaryId = R.string.hide_home_labels_summary,
                icon = Icons.Outlined.SubtitlesOff
            )
            sliderPreference(
                key = HailData.HOME_FONT_SIZE,
                defaultValue = 14f,
                title = { Text(text = stringResource(R.string.home_font_size)) },
                valueRange = 11f..16f,
                valueSteps = 4,
                enabled = { !hideHomeLabels.value },
                icon = { Icon(imageVector = Icons.Outlined.TextFields, contentDescription = null) },
                valueText = { Text(text = "%.0f".format(it)) },
            )
            switchPreference(
                key = HailData.FUZZY_SEARCH,
                defaultValue = false,
                titleId = R.string.fuzzy_search,
                icon = Icons.AutoMirrored.Outlined.ManageSearch
            )
            switchPreference(
                key = HailData.NINE_KEY_SEARCH,
                defaultValue = false,
                titleId = R.string.nine_key,
                icon = Icons.Outlined.Dialpad
            )
            listPreference(
                key = HailData.TILE_ACTION,
                defaultValue = HailData.tileAction,
                values = HailData.TILE_ACTION_VALUES,
                entriesId = R.array.tile_action_entries,
                titleId = R.string.tile_action,
                icon = Icons.Outlined.DashboardCustomize
            )
            horizontalDivider()
            preferenceCategory(key = "auto_freeze", title = { Text(text = stringResource(R.string.auto_freeze)) })
            switchPreference(
                rememberState = { autoFreezeAfterLock },
                onValueChange = { _, value ->
                    if (value) ensureNotificationPermission()
                    app.setAutoFreezeService(value)
                    statusTick++
                    true
                },
                titleId = R.string.auto_freeze_after_lock,
                icon = Icons.Outlined.ScreenLockPortrait
            )
            sliderPreference(
                key = HailData.AUTO_FREEZE_DELAY,
                defaultValue = 0f,
                title = { Text(text = stringResource(R.string.auto_freeze_delay)) },
                valueRange = 0f..30f,
                valueSteps = 29,
                enabled = { autoFreezeAfterLock.value },
                icon = { Icon(imageVector = Icons.Outlined.LockClock, contentDescription = null) },
                valueText = { Text(text = "%.0f".format(it)) },
            )
            switchPreference(
                rememberState = { autoFreezeOnExit },
                onValueChange = { _, value ->
                    if (value && !HSystem.checkOpUsageStats(requireContext())) {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else {
                        if (value) ensureNotificationPermission()
                        app.setAutoFreezeService(autoFreezeOnExit = value)
                        true
                    }
                },
                titleId = R.string.auto_freeze_on_exit,
                icon = Icons.AutoMirrored.Outlined.ExitToApp
            )
            sliderPreference(
                key = HailData.AUTO_FREEZE_EXIT_DELAY,
                defaultValue = 30f,
                title = { Text(text = stringResource(R.string.auto_freeze_exit_delay)) },
                valueRange = 0f..120f,
                valueSteps = 11,
                enabled = { autoFreezeOnExit.value },
                icon = { Icon(imageVector = Icons.Outlined.Timer, contentDescription = null) },
                valueText = { Text(text = "%.0f s".format(it)) },
            )
            preference(
                key = "pause_auto_freeze",
                title = {
                    val paused = remember(statusTick) { HailData.isAutoFreezePaused }
                    Text(
                        text = stringResource(
                            if (paused) R.string.action_resume_auto_freeze
                            else R.string.action_pause_auto_freeze
                        )
                    )
                },
                summary = {
                    val paused = remember(statusTick) { HailData.isAutoFreezePaused }
                    if (paused) {
                        val until = DateFormat.getTimeInstance(DateFormat.SHORT)
                            .format(Date(HailData.autoFreezePausedUntil))
                        Text(text = stringResource(R.string.auto_freeze_paused_until, until))
                    } else {
                        Text(text = stringResource(R.string.auto_freeze_pause_summary))
                    }
                },
                enabled = autoFreezeAfterLock.value || autoFreezeOnExit.value,
                icon = { Icon(imageVector = Icons.Outlined.PauseCircleOutline, contentDescription = null) },
                onClick = {
                    if (HailData.isAutoFreezePaused) {
                        HailData.resumeAutoFreeze()
                        statusTick++
                    } else {
                        showPauseDurationDialog { statusTick++ }
                    }
                }
            )
            switchPreference(
                key = HailData.SKIP_WHILE_CHARGING,
                defaultValue = false,
                titleId = R.string.skip_while_charging,
                enabled = autoFreezeAfterLock.value || autoFreezeOnExit.value,
                icon = Icons.Outlined.BatteryChargingFull
            )
            switchPreference(
                key = HailData.SKIP_FOREGROUND_APP,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value && !HSystem.checkOpUsageStats(requireContext())) {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else true
                },
                titleId = R.string.skip_foreground_app,
                enabled = autoFreezeAfterLock.value,
                icon = Icons.Outlined.Android
            )
            switchPreference(
                key = HailData.SKIP_NOTIFYING_APP,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value && !HSystem.isNotificationListenerEnabled(requireContext())) {
                        app.setAutoFreezeServiceEnabled(true)
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else true
                },
                titleId = R.string.skip_notifying_app,
                enabled = autoFreezeAfterLock.value || autoFreezeOnExit.value,
                icon = Icons.Outlined.NotificationsActive
            )
            switchPreference(
                key = HailData.SKIP_PLAYING_MEDIA,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value && !HSystem.isNotificationListenerEnabled(requireContext())) {
                        app.setAutoFreezeServiceEnabled(true)
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else true
                },
                titleId = R.string.skip_playing_media,
                enabled = autoFreezeAfterLock.value || autoFreezeOnExit.value,
                icon = Icons.Outlined.MusicNote
            )
            listPreference(
                key = HailData.AUTO_FREEZE_NEW_APPS,
                defaultValue = HailData.NEW_APP_NONE,
                onValueChange = { _, value ->
                    if (value != HailData.NEW_APP_NONE) ensureNotificationPermission()
                    app.setAutoFreezeService(autoFreezeNewApps = value)
                    true
                },
                values = HailData.AUTO_FREEZE_NEW_APP_VALUES,
                entriesId = R.array.new_app_entries,
                titleId = R.string.auto_freeze_new_apps,
                icon = Icons.Outlined.NewReleases
            )
            horizontalDivider()
            preferenceCategory(key = "shortcuts", title = { Text(text = stringResource(R.string.title_shortcuts)) })
            preference(
                key = "add_pin_shortcut",
                title = { Text(text = stringResource(R.string.action_add_pin_shortcut)) },
                icon = { Icon(imageVector = Icons.AutoMirrored.Outlined.Shortcut, contentDescription = null) },
                onClick = ::addPinShortcut
            )
            listPreference(
                key = HailData.DYNAMIC_SHORTCUT_ACTION,
                defaultValue = HailData.ACTION_NONE,
                onValueChange = { _, action ->
                    HShortcuts.removeAllDynamicShortcuts()
                    HShortcuts.addDynamicShortcutAction(action)
                    true
                },
                values = HailData.DYNAMIC_SHORTCUT_ACTIONS,
                entriesId = R.array.dynamic_shortcut_entries,
                titleId = R.string.dynamic_shortcut_action,
                icon = Icons.Outlined.AppShortcut
            )
            preference(
                key = "clear_dynamic_shortcuts",
                title = { Text(text = stringResource(R.string.action_clear_dynamic_shortcuts)) },
                icon = { Icon(imageVector = Icons.Outlined.CleaningServices, contentDescription = null) },
                onClick = ::resetDynamicShortcuts
            )
            horizontalDivider()
            preferenceCategory(key = "file_opener", title = { Text(text = stringResource(R.string.file_opener_title)) })
            switchPreference(
                key = HailData.FILE_OPENER_ENABLED,
                defaultValue = false,
                onValueChange = { _, value ->
                    app.setFileOpenerEnabled(value)
                    statusTick++
                    true
                },
                titleId = R.string.file_opener_title,
                summaryId = R.string.file_opener_summary,
                icon = Icons.Outlined.Description
            )
            preference(
                key = "file_opener_rules",
                title = { Text(text = stringResource(R.string.file_opener_rules)) },
                summary = {
                    val count = remember(statusTick) { HailData.getFileOpenerRules().size }
                    Text(
                        text = if (count == 0) {
                            stringResource(R.string.file_opener_rules_empty)
                        } else {
                            resources.getQuantityString(R.plurals.file_opener_rules_count, count, count)
                        }
                    )
                },
                icon = { Icon(imageVector = Icons.Outlined.Tune, contentDescription = null) },
                onClick = { showFileOpenerRulesDialog { statusTick++ } }
            )
            horizontalDivider()
            preferenceCategory(key = "backup", title = { Text(text = stringResource(R.string.title_backup_restore)) })
            preference(
                key = "export_backup",
                title = { Text(text = stringResource(R.string.action_export_backup)) },
                summary = { Text(text = stringResource(R.string.summary_export_backup)) },
                icon = { Icon(imageVector = Icons.Outlined.UploadFile, contentDescription = null) },
                onClick = {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    exportBackupLauncher.launch("hail-next-backup-$stamp.json")
                }
            )
            preference(
                key = "import_backup",
                title = { Text(text = stringResource(R.string.action_import_backup)) },
                summary = { Text(text = stringResource(R.string.summary_import_backup)) },
                icon = { Icon(imageVector = Icons.Outlined.Download, contentDescription = null) },
                onClick = {
                    importBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                }
            )
            horizontalDivider()
            preference(
                key = "about",
                title = { Text(text = stringResource(R.string.title_about)) },
                summary = { Text(text = stringResource(R.string.summary_about, HailData.VERSION)) },
                icon = { Icon(imageVector = Icons.Outlined.Info, contentDescription = null) },
                onClick = {
                    findNavController().navigate(R.id.nav_about)
                }
            )
        }
    }

    private fun LazyListScope.horizontalDivider() = item { Spacer(modifier = Modifier.height(8.dp)) }

    private fun LazyListScope.switchPreference(
        rememberState: @Composable () -> MutableState<Boolean>,
        onValueChange: (MutableState<Boolean>, Boolean) -> Boolean = { _, _ -> true },
        @StringRes titleId: Int,
        @StringRes summaryId: Int? = null,
        enabled: Boolean = true,
        icon: ImageVector,
    ) = item(key = titleId, contentType = "SwitchPreference") {
        val state = rememberState()
        SwitchPreference(
            value = state.value,
            onValueChange = { if (onValueChange(state, it)) state.value = it },
            title = { Text(text = stringResource(titleId)) },
            summary = summaryId?.let { id -> { Text(text = stringResource(id)) } },
            enabled = enabled,
            icon = { Icon(imageVector = icon, contentDescription = null) })
    }

    private fun LazyListScope.switchPreference(
        key: String,
        defaultValue: Boolean,
        onValueChange: (MutableState<Boolean>, Boolean) -> Boolean = { _, _ -> true },
        @StringRes titleId: Int,
        @StringRes summaryId: Int? = null,
        enabled: Boolean = true,
        icon: ImageVector,
    ) = switchPreference(
        rememberState = { rememberPreferenceState(key, defaultValue) },
        onValueChange = onValueChange,
        titleId = titleId,
        summaryId = summaryId,
        enabled = enabled,
        icon = icon
    )

    private fun LazyListScope.listPreference(
        rememberState: @Composable () -> MutableState<String>,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @StringRes titleId: Int,
        icon: ImageVector,
        summary: @Composable (String) -> String,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU,
        valueToText: (String) -> String
    ) = item(key = titleId, contentType = "ListPreference") {
        val state = rememberState()
        ListPreference(
            value = state.value,
            onValueChange = { if (onValueChange(state, it)) state.value = it },
            values = values,
            title = { Text(text = stringResource(titleId)) },
            icon = { Icon(imageVector = icon, contentDescription = null) },
            summary = { Text(text = summary(state.value)) },
            type = type,
            valueToText = { AnnotatedString(valueToText(it)) })
    }

    private fun LazyListScope.listPreference(
        rememberState: @Composable () -> MutableState<String>,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @ArrayRes entriesId: Int,
        @StringRes titleId: Int,
        icon: ImageVector,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU
    ) = listPreference(
        rememberState = rememberState,
        onValueChange = onValueChange,
        values = values,
        titleId = titleId,
        icon = icon,
        summary = { it.toEntry(values, entriesId) },
        type = type,
        valueToText = { it.toEntry(values, entriesId) })

    private fun LazyListScope.listPreference(
        key: String,
        defaultValue: String,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @StringRes titleId: Int,
        icon: ImageVector,
        summary: @Composable (String) -> String,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU,
        valueToText: (String) -> String
    ) = listPreference(
        rememberState = { rememberPreferenceState(key, defaultValue) },
        onValueChange = onValueChange,
        values = values,
        titleId = titleId,
        icon = icon,
        summary = summary,
        type = type,
        valueToText = valueToText
    )

    private fun LazyListScope.listPreference(
        key: String,
        defaultValue: String,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @ArrayRes entriesId: Int,
        @StringRes titleId: Int,
        icon: ImageVector,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU
    ) = listPreference(
        key = key,
        defaultValue = defaultValue,
        onValueChange = onValueChange,
        values = values,
        titleId = titleId,
        icon = icon,
        summary = { it.toEntry(values, entriesId) },
        type = type,
        valueToText = { it.toEntry(values, entriesId) })

    @Composable
    private fun StatusBannerCard(
        statusText: String,
        dotColor: Color,
        showFixButton: Boolean,
        onRefresh: () -> Unit,
        onReauthorize: () -> Unit
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = statusText.ifEmpty { "..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (showFixButton) {
                    TextButton(onClick = onReauthorize) {
                        Text(stringResource(R.string.action_authorize))
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.action_refresh_status)
                    )
                }
            }
        }
    }

    @Composable
    private fun WorkingModeStatusCard(
        workingMode: String,
        refreshTick: Int,
        onRefresh: () -> Unit,
        onReauthorize: () -> Unit
    ) {
        val statusText by produceState(initialValue = "", workingMode, refreshTick) {
            value = withContext(Dispatchers.IO) { buildWorkingModeStatus(workingMode) }
        }
        val showFixButton = workingMode.startsWith(HailData.DHIZUKU) && (
            statusText == getString(R.string.status_dhizuku_unbound) ||
                statusText == getString(R.string.status_dhizuku_denied)
            )
        val dotColor = when {
            workingMode == HailData.MODE_DEFAULT || statusText.isEmpty() ->
                MaterialTheme.colorScheme.outline

            statusText == getString(R.string.status_dhizuku_unbound) ||
                statusText == getString(R.string.status_dhizuku_denied) ||
                statusText == getString(R.string.permission_denied) ||
                statusText == getString(R.string.shizuku_missing) ||
                statusText == getString(R.string.status_inactive) -> MaterialTheme.colorScheme.error

            else -> Color(0xFF22C55E)
        }
        StatusBannerCard(statusText, dotColor, showFixButton, onRefresh, onReauthorize)
    }

    @Composable
    private fun KillMethodStatusCard(
        killMethod: String,
        refreshTick: Int,
        onRefresh: () -> Unit,
        onReauthorize: () -> Unit
    ) {
        val statusText by produceState(initialValue = "", killMethod, refreshTick) {
            value = withContext(Dispatchers.IO) { buildKillMethodStatus(killMethod) }
        }
        val isError = statusText == getString(R.string.status_kill_none_ready) ||
            statusText == getString(R.string.status_dhizuku_unbound) ||
            statusText == getString(R.string.status_dhizuku_denied) ||
            statusText == getString(R.string.permission_denied) ||
            statusText == getString(R.string.shizuku_missing)
        val dotColor = when {
            killMethod == HailData.KILL_METHOD_NONE || statusText.isEmpty() ->
                MaterialTheme.colorScheme.outline

            isError -> MaterialTheme.colorScheme.error
            else -> Color(0xFF22C55E)
        }
        val showFixButton = killMethod != HailData.KILL_METHOD_NONE && isError
        StatusBannerCard(statusText, dotColor, showFixButton, onRefresh, onReauthorize)
    }

    private fun buildKillMethodStatus(killMethod: String): String = when (killMethod) {
        HailData.KILL_METHOD_NONE -> getString(R.string.status_kill_idle)
        HailData.KILL_METHOD_SHIZUKU -> when {
            !Shizuku.pingBinder() -> getString(R.string.shizuku_missing)
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                getString(R.string.permission_denied)
            else -> getString(R.string.status_kill_shizuku_ready, if (HShizuku.isRoot) "Root" else "ADB")
        }

        HailData.KILL_METHOD_DHIZUKU -> {
            val st = HDhizuku.getStatus()
            when {
                !st.bound -> getString(R.string.status_dhizuku_unbound)
                !st.permissionGranted -> getString(R.string.status_dhizuku_denied)
                else -> {
                    val role = when (st.ownerType) {
                        HDhizuku.OwnerType.DEVICE_OWNER -> getString(R.string.owner_role_device)
                        HDhizuku.OwnerType.PROFILE_OWNER -> getString(R.string.owner_role_profile)
                        HDhizuku.OwnerType.ADMIN -> getString(R.string.owner_role_admin)
                        HDhizuku.OwnerType.NONE -> getString(R.string.owner_role_none)
                    }
                    getString(R.string.status_kill_dhizuku_ready, role)
                }
            }
        }

        else -> when {
            HShizuku.isReady() -> getString(R.string.status_kill_shizuku_ready, if (HShizuku.isRoot) "Root" else "ADB")
            HDhizuku.isReady() -> {
                val st = HDhizuku.getStatus()
                val role = when (st.ownerType) {
                    HDhizuku.OwnerType.DEVICE_OWNER -> getString(R.string.owner_role_device)
                    HDhizuku.OwnerType.PROFILE_OWNER -> getString(R.string.owner_role_profile)
                    HDhizuku.OwnerType.ADMIN -> getString(R.string.owner_role_admin)
                    HDhizuku.OwnerType.NONE -> getString(R.string.owner_role_none)
                }
                getString(R.string.status_kill_dhizuku_ready, role)
            }
            else -> getString(R.string.status_kill_none_ready)
        }
    }

    private fun buildWorkingModeStatus(mode: String): String = when {
        mode == HailData.MODE_DEFAULT -> getString(R.string.status_mode_idle)
        mode.startsWith(HailData.DHIZUKU) -> {
            val st = HDhizuku.getStatus()
            when {
                !st.bound -> getString(R.string.status_dhizuku_unbound)
                !st.permissionGranted -> getString(R.string.status_dhizuku_denied)
                else -> {
                    val role = when (st.ownerType) {
                        HDhizuku.OwnerType.DEVICE_OWNER -> getString(R.string.owner_role_device)
                        HDhizuku.OwnerType.PROFILE_OWNER -> getString(R.string.owner_role_profile)
                        HDhizuku.OwnerType.ADMIN -> getString(R.string.owner_role_admin)
                        HDhizuku.OwnerType.NONE -> getString(R.string.owner_role_none)
                    }
                    val path = if (st.delegationGranted) {
                        getString(R.string.dhizuku_path_delegation_and_binder)
                    } else {
                        getString(R.string.dhizuku_path_binder_wrapper)
                    }
                    getString(
                        R.string.status_dhizuku_ready,
                        role,
                        st.ownerPackage ?: "?",
                        path
                    )
                }
            }
        }

        mode.startsWith(HailData.OWNER) -> when {
            HPolicy.isDeviceOwnerActive -> getString(R.string.status_owner_device_active)
            HPolicy.isProfileOwner -> getString(R.string.status_owner_profile_active)
            else -> getString(R.string.status_inactive)
        }

        mode.startsWith(HailData.SHIZUKU) -> when {
            !Shizuku.pingBinder() -> getString(R.string.shizuku_missing)
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                getString(R.string.permission_denied)
            else -> getString(
                R.string.status_shizuku_ready,
                if (HShizuku.isRoot) "Root" else "ADB"
            )
        }

        mode.startsWith(HailData.ISLAND) -> {
            HIsland.checkOwnerApp()
            val granted = HIsland.freezePermissionGranted() || HIsland.suspendPermissionGranted()
            if (granted) getString(R.string.status_active) else getString(R.string.status_inactive)
        }

        mode.startsWith(HailData.SU) ->
            if (HShell.checkSU) getString(R.string.status_active) else getString(R.string.status_inactive)

        mode.startsWith(HailData.PRIVAPP) ->
            if (HPackages.isPrivilegedApp(app.packageName)) getString(R.string.status_active)
            else getString(R.string.status_inactive)

        else -> getString(R.string.status_active)
    }

    private fun ensureNotificationPermission() {
        if (HTarget.T && ContextCompat.checkSelfPermission(
                requireContext(),
                POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissionLauncher.launch(POST_NOTIFICATIONS)
        }
    }

    private fun openKillLaunchRuleEditor(pkg: String, label: String, onChanged: () -> Unit) {
        AppPickerDialog.showKillOnLaunchPicker(
            activity = requireActivity(),
            layoutInflater = layoutInflater,
            triggerPkg = pkg,
            triggerLabel = label
        ) {
            app.setAutoFreezeService()
            onChanged()
        }
    }

    private fun pickTriggerAppForKillRule(prioritized: Set<String>, onChanged: () -> Unit) {
        AppPickerDialog.showSingleAppChooser(
            activity = requireActivity(),
            layoutInflater = layoutInflater,
            title = getString(R.string.kill_on_launch_pick_trigger),
            prioritizedPackages = prioritized
        ) { pkg, label ->
            openKillLaunchRuleEditor(pkg, label, onChanged)
        }
    }

    private fun showKillOnLaunchRulesDialog(onChanged: () -> Unit) {
        val rules = HailData.getAllKillOnLaunchRules()
        if (rules.isEmpty()) {
            pickTriggerAppForKillRule(emptySet(), onChanged)
            return
        }
        val entries = rules.entries.map { (pkg, targets) ->
            val label = HailData.getAppInfo(pkg)?.name?.toString()
                ?: HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(app.packageManager)?.toString()
                ?: pkg
            Triple(pkg, label, targets.size)
        }.sortedBy { it.second.lowercase() }
        val labels = entries.map { (_, label, count) ->
            val countText = resources.getQuantityString(R.plurals.tag_app_count, count, count)
            "$label · $countText"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.action_kill_on_launch)
            .setItems(labels) { _, which ->
                val (pkg, label, _) = entries[which]
                openKillLaunchRuleEditor(pkg, label, onChanged)
            }
            .setNeutralButton(R.string.kill_on_launch_add_rule) { _, _ ->
                pickTriggerAppForKillRule(rules.keys, onChanged)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showFileOpenerRulesDialog(onChanged: () -> Unit) {
        val entries = HailData.getFileOpenerRules().entries.sortedBy { it.key }
        if (entries.isEmpty()) {
            MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.file_opener_rules)
                .setMessage(R.string.file_opener_no_rule_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val labels = entries.map { (mime, pkg) ->
            val appName = HPackages.getApplicationInfoOrNull(pkg)
                ?.loadLabel(requireContext().packageManager)?.toString() ?: pkg
            "$mime  →  $appName"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.file_opener_rules)
            .setItems(labels) { _, which ->
                val target = entries[which]
                MaterialAlertDialogBuilder(requireActivity())
                    .setTitle(target.key)
                    .setMessage(labels[which])
                    .setPositiveButton(R.string.file_opener_remove_rule) { _, _ ->
                        HailData.removeFileOpenerRule(target.key)
                        onChanged()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            .setNeutralButton(R.string.file_opener_clear_all) { _, _ ->
                HailData.clearFileOpenerRules()
                onChanged()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showPauseDurationDialog(onChanged: () -> Unit) {
        val minutes = intArrayOf(30, 60, 120)
        val labels = Array(minutes.size) { i ->
            resources.getQuantityString(R.plurals.deferred_task_entry, minutes[i], minutes[i])
        }
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.action_pause_auto_freeze)
            .setItems(labels) { _, which ->
                HailData.pauseAutoFreeze(minutes[which])
                onChanged()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun String.toEntry(values: List<String>, @ArrayRes entriesId: Int): String =
        resources.getStringArray(entriesId)[values.indexOf(this)]

    private fun resetDynamicShortcuts() {
        HShortcuts.removeAllDynamicShortcuts()
        HShortcuts.addDynamicShortcutAction(HailData.dynamicShortcutAction)
    }

    private fun iconPackName(pack: String): String = if (pack == HailData.ACTION_NONE) getString(R.string.action_none)
    else HPackages.getApplicationInfoOrNull(pack)?.loadLabel(app.packageManager)?.toString() ?: pack

    private fun addPinShortcut() {
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_add_pin_shortcut)
            .setItems(R.array.pin_shortcut_entries) { _, which ->
                when (which) {
                    0 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_freeze_tag)
                        .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_frozen_shortcut
                                )!!,
                                HailApi.ACTION_FREEZE_TAG + tag,
                                tag,
                                HailApi.getIntentForTag(HailApi.ACTION_FREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    1 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_unfreeze_tag)
                        .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_unfrozen_shortcut
                                )!!,
                                HailApi.ACTION_UNFREEZE_TAG + tag,
                                tag,
                                HailApi.getIntentForTag(HailApi.ACTION_UNFREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    2 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_ALL,
                        getString(R.string.action_freeze_all),
                        Intent(HailApi.ACTION_FREEZE_ALL)
                    )

                    3 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_unfrozen_shortcut
                        )!!,
                        HailApi.ACTION_UNFREEZE_ALL,
                        getString(R.string.action_unfreeze_all),
                        Intent(HailApi.ACTION_UNFREEZE_ALL)
                    )

                    4 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_NON_WHITELISTED,
                        getString(R.string.action_freeze_non_whitelisted),
                        Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED)
                    )

                    5 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!, HailApi.ACTION_LOCK, getString(R.string.action_lock), Intent(HailApi.ACTION_LOCK)
                    )

                    6 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!,
                        HailApi.ACTION_LOCK_FREEZE,
                        getString(R.string.action_lock_freeze),
                        Intent(HailApi.ACTION_LOCK_FREEZE)
                    )

                    7 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_add_tag_to_home)
                        .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                            HShortcuts.showAddTagToHomeDialog(
                                requireActivity(),
                                HailData.tags[index].second
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun requestDhizukuAccess(onGranted: () -> Unit): Boolean = runCatching {
        when {
            !Dhizuku.init(app) -> {
                HUI.showToast(R.string.permission_denied)
                false
            }

            Dhizuku.isPermissionGranted() -> {
                HDhizuku.init()
                true
            }

            else -> {
                lifecycleScope.launch {
                    val result = callbackFlow {
                        Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
                            override fun onRequestPermission(grantResult: Int) {
                                trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                            }
                        })
                        awaitClose()
                    }.first()
                    if (result) {
                        HDhizuku.init()
                        onGranted()
                    }
                }
                false
            }
        }
    }.getOrElse {
        HLog.e(it)
        HUI.showToast(R.string.permission_denied)
        false
    }

    private fun requestShizukuAccess(onGranted: () -> Unit): Boolean = runCatching {
        when {
            Shizuku.isPreV11() -> throw IllegalStateException("unsupported shizuku version")
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> true
            Shizuku.shouldShowRequestPermissionRationale() -> {
                HUI.showToast(R.string.permission_denied)
                false
            }

            else -> {
                lifecycleScope.launch {
                    val result = callbackFlow {
                        val shizukuRequestCode = 0
                        val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                            if (requestCode != shizukuRequestCode) return@OnRequestPermissionResultListener
                            trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                        }
                        Shizuku.addRequestPermissionResultListener(listener)
                        Shizuku.requestPermission(shizukuRequestCode)
                        awaitClose {
                            Shizuku.removeRequestPermissionResultListener(listener)
                        }
                    }.first()
                    if (result) onGranted()
                }
                false
            }
        }
    }.getOrElse {
        HLog.e(it)
        HUI.showToast(R.string.shizuku_missing)
        false
    }

    fun onKillMethodChange(
        rememberState: MutableState<String>,
        method: String,
        onAuthorized: () -> Unit = {}
    ): Boolean = when (method) {
        HailData.KILL_METHOD_SHIZUKU -> requestShizukuAccess {
            rememberState.value = method
            app.setAutoFreezeService(killMethod = method)
            app.setBootKillReceiverEnabled(HailData.getKillOnBootPackages().isNotEmpty())
            onAuthorized()
        }
        HailData.KILL_METHOD_DHIZUKU -> requestDhizukuAccess {
            rememberState.value = method
            app.setAutoFreezeService(killMethod = method)
            app.setBootKillReceiverEnabled(HailData.getKillOnBootPackages().isNotEmpty())
            onAuthorized()
        }
        HailData.KILL_METHOD_AUTO -> {
            if (!HShizuku.isReady() && !HDhizuku.isReady()) {
                if (runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
                    requestShizukuAccess {
                        rememberState.value = method
                        app.setAutoFreezeService(killMethod = method)
                        app.setBootKillReceiverEnabled(HailData.getKillOnBootPackages().isNotEmpty())
                        onAuthorized()
                    }
                } else if (runCatching { Dhizuku.init(app) }.getOrDefault(false)) {
                    requestDhizukuAccess {
                        rememberState.value = method
                        app.setAutoFreezeService(killMethod = method)
                        app.setBootKillReceiverEnabled(HailData.getKillOnBootPackages().isNotEmpty())
                        onAuthorized()
                    }
                }
            }
            app.setAutoFreezeService(killMethod = method)
            app.setBootKillReceiverEnabled(HailData.getKillOnBootPackages().isNotEmpty())
            true
        }
        else -> {
            app.setAutoFreezeService(killMethod = method)
            app.setBootKillReceiverEnabled(false)
            true
        }
    }

    fun onWorkingModeChange(
        rememberState: MutableState<String>,
        mode: String,
        onAuthorized: () -> Unit = {}
    ): Boolean {
        // Show/hide terminal menu.
        activity.invalidateOptionsMenu()
        when {
            mode.startsWith(HailData.OWNER) -> if (!HPolicy.isDeviceOwnerActive) {
                MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.title_set_owner)
                    .setMessage(getString(R.string.msg_set_owner, HPolicy.ADB_COMMAND))
                    .setPositiveButton(android.R.string.ok, null)
                    .setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(HPolicy.ADB_COMMAND) }.show()
                    .findViewById<MaterialTextView>(android.R.id.message)?.setTextIsSelectable(true)
                return false
            }

            mode.startsWith(HailData.DHIZUKU) -> return requestDhizukuAccess {
                rememberState.value = mode
                onAuthorized()
            }

            mode.startsWith(HailData.SU) -> if (!HShell.checkSU) {
                HUI.showToast(R.string.permission_denied)
                return false
            }

            mode == HailData.MODE_JAILBREAK_DISABLE -> if (
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    CHANGE_COMPONENT_ENABLED_STATE
                ) == PackageManager.PERMISSION_DENIED
                && !HShell.grantPermission(requireContext().packageName, CHANGE_COMPONENT_ENABLED_STATE)
            ) {
                HUI.showToast(R.string.permission_denied)
                return false
            }

            mode.startsWith(HailData.SHIZUKU) -> return requestShizukuAccess {
                rememberState.value = mode
                onAuthorized()
            }

            mode.startsWith(HailData.ISLAND) -> return runCatching {
                when {
                    mode == HailData.MODE_ISLAND_HIDE && HIsland.freezePermissionGranted() -> true
                    mode == HailData.MODE_ISLAND_SUSPEND && HIsland.suspendPermissionGranted() -> true
                    else -> {
                        lifecycleScope.launch {
                            requestPermissionLauncher.launch(
                                if (mode == HailData.MODE_ISLAND_HIDE) HIsland.PERMISSION_FREEZE_PACKAGE
                                else HIsland.PERMISSION_SUSPEND_PACKAGE
                            )
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.permission_denied)
                false
            }.also {
                if (it) {
                    HIsland.checkOwnerApp()
                }
            }

            mode.startsWith(HailData.PRIVAPP) -> if (!HPackages.isPrivilegedApp(app.packageName)) {
                HUI.showToast(R.string.permission_denied)
                return false
            }
        }

        return true
    }

    private suspend fun onTerminalResult(exitValue: Int, msg: String?) = withContext(Dispatchers.Main) {
        if (exitValue == 0 && msg.isNullOrBlank()) return@withContext
        MaterialAlertDialogBuilder(requireActivity()).apply {
            if (!msg.isNullOrBlank()) {
                if (exitValue != 0) {
                    setTitle(getString(R.string.operation_failed, exitValue.toString()))
                }
                setMessage(msg)
                setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(msg) }
            } else if (exitValue != 0) {
                setMessage(getString(R.string.operation_failed, exitValue.toString()))
            }
        }.setPositiveButton(android.R.string.ok, null).show().findViewById<MaterialTextView>(android.R.id.message)
            ?.setTextIsSelectable(true)
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_terminal -> showTerminalDialog()
            R.id.action_remove_owner -> (requireActivity() as MainActivity).ownerRemoveDialog()
            R.id.action_help -> HUI.openLink(HailData.URL_README)
        }
        return false
    }

    override fun onStop() {
        super.onStop()
        HailAppWidgetProvider.updateWidgets(app)
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_settings, menu)
    }

    override fun onPrepareMenu(menu: Menu) {
        super.onPrepareMenu(menu)
        if (HailData.workingMode.startsWith(HailData.SU) || HailData.workingMode.startsWith(
                HailData.SHIZUKU
            )
        ) menu.findItem(R.id.action_terminal).isVisible = true
        else if (HPolicy.isDeviceOwnerActive) menu.findItem(R.id.action_remove_owner).isVisible = true
    }

    private fun showTerminalDialog() {
        val binding = DialogInputBinding.inflate(layoutInflater)
        binding.inputLayout.setHint(R.string.command)
        binding.editText.run {
            setSingleLine()
            filters = arrayOf()
        }
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_terminal).setView(binding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val result = AppManager.execute(binding.editText.text.toString())
                    onTerminalResult(result.first, result.second)
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}