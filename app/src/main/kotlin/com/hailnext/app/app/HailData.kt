package com.hailnext.app.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.R
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HDhizuku
import com.hailnext.app.utils.HFiles
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.HShortcuts
import com.hailnext.app.widget.HailAppWidgetProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object HailData {
    data class BackupImportResult(val appCount: Int, val tagCount: Int, val settingsRestored: Boolean)

    const val URL_WHY_FREE_SOFTWARE = "https://www.gnu.org/philosophy/free-software-even-more-important.html"
    const val URL_GITHUB = "https://github.com/Kashif024/Hail-Next"
    const val URL_README = "$URL_GITHUB#readme"
    const val URL_RELEASES = "$URL_GITHUB/releases"
    const val URL_TELEGRAM = "https://t.me/+yvRXYTounDIxODFl"
    const val URL_QQ = "http://qm.qq.com/cgi-bin/qm/qr?k=I2g_Ymanc6bQMo4cVKTG0knARE0twtSG"
    const val URL_FDROID = "https://f-droid.org/packages/${BuildConfig.APPLICATION_ID}"
    const val URL_ALIPAY = "https://qr.alipay.com/tsx02922ajwj6xekqyd1rbf"
    const val URL_ALIPAY_API = "alipays://platformapi/startapp?saId=10000007&qrcode=$URL_ALIPAY"
    const val URL_KOFI = "https://ko-fi.com/aistra0528"
    const val URL_LIBERAPAY = "https://liberapay.com/aistra0528"
    const val URL_PAYPAL = "https://www.paypal.me/aistra0528"
    const val URL_TRANSLATE = "https://hosted.weblate.org/engage/hail/"
    const val VERSION = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    private const val KEY_ID = "id"
    const val KEY_TAG = "tag"
    const val KEY_TAG_ID = "tag_id"
    private const val KEY_TAGS = "tags"
    private const val KEY_PINNED = "pinned"
    private const val KEY_WHITELISTED = "whitelisted"
    private const val KEY_KEEP_FROZEN = "keep_frozen"
    private const val KEY_FREEZE_METHOD = "freeze_method"
    private const val KEY_HIDDEN = "hidden"
    private const val KEY_SUPPORTING_APPS = "supporting_apps"
    private const val KEY_KILL_APPS = "kill_apps"
    private const val KEY_CUSTOM_LABEL = "custom_label"
    private const val KEY_CUSTOM_ICON_FILE = "custom_icon_file"
    private const val KEY_CUSTOM_ICON_B64 = "custom_icon_b64"
    private const val KEY_SHORTCUT_LABEL = "label"
    private const val KEY_SHORTCUT_TARGET_PKG = "target_package"
    private const val KEY_SHORTCUT_INTENT_URI = "intent_uri"
    private const val KEY_SHORTCUT_ID = "shortcut_id"
    private const val KEY_SHORTCUT_ICON_FILE = "icon_file"
    private const val KEY_SHORTCUT_ICON_B64 = "icon_b64"
    private const val KEY_FOLDER_NAME = "name"
    private const val KEY_FOLDER_APPS = "apps"
    private const val KEY_FOLDER_SHORTCUTS = "shortcuts"
    const val KEY_PACKAGE = "package"
    const val KEY_FROZEN = "frozen"
    private const val SORT_BY = "sort_by"
    const val SORT_NAME = "name"
    const val SORT_INSTALL = "install"
    const val SORT_UPDATE = "update"
    const val SORT_STATE = "state"
    const val FILTER_USER_APPS = "filter_user_apps"
    const val FILTER_SYSTEM_APPS = "filter_system_apps"
    const val FILTER_FROZEN_APPS = "filter_frozen_apps"
    const val FILTER_UNFROZEN_APPS = "filter_unfrozen_apps"
    private const val HOME_SORT_BY = "home_sort_by"
    const val HOME_FILTER_FROZEN = "home_filter_frozen"
    const val HOME_FILTER_UNFROZEN = "home_filter_unfrozen"
    const val HOME_FILTER_WHITELISTED_ONLY = "home_filter_whitelisted_only"
    const val OWNER = "owner_"
    const val DHIZUKU = "dhizuku_"
    const val SU = "su_"
    const val JAILBREAK = "jailbreak_"
    const val SHIZUKU = "shizuku_"
    const val ISLAND = "island_"
    const val PRIVAPP = "privapp_"
    const val STOP = "stop"
    const val DISABLE = "disable"
    const val HIDE = "hide"
    const val SUSPEND = "suspend"
    const val WORKING_MODE = "working_mode"
    const val MODE_DEFAULT = "default"
    const val MODE_SHIZUKU_STOP = SHIZUKU + STOP
    const val MODE_SHIZUKU_DISABLE = SHIZUKU + DISABLE
    const val MODE_SHIZUKU_HIDE = SHIZUKU + HIDE
    const val MODE_SHIZUKU_SUSPEND = SHIZUKU + SUSPEND
    const val MODE_SU_STOP = SU + STOP
    const val MODE_SU_DISABLE = SU + DISABLE
    const val MODE_SU_HIDE = SU + HIDE
    const val MODE_SU_SUSPEND = SU + SUSPEND
    const val MODE_JAILBREAK_DISABLE = JAILBREAK + DISABLE
    const val MODE_DHIZUKU_HIDE = DHIZUKU + HIDE
    const val MODE_DHIZUKU_SUSPEND = DHIZUKU + SUSPEND
    const val MODE_OWNER_HIDE = OWNER + HIDE
    const val MODE_OWNER_SUSPEND = OWNER + SUSPEND
    const val MODE_ISLAND_HIDE = ISLAND + HIDE
    const val MODE_ISLAND_SUSPEND = ISLAND + SUSPEND
    const val MODE_PRIVAPP_STOP = PRIVAPP + STOP
    const val MODE_PRIVAPP_DISABLE = PRIVAPP + DISABLE
    val WORKING_MODE_VALUES = listOf(
        MODE_DEFAULT,
        MODE_SHIZUKU_STOP,
        MODE_SHIZUKU_DISABLE,
        MODE_SHIZUKU_HIDE,
        MODE_SHIZUKU_SUSPEND,
        MODE_SU_STOP,
        MODE_SU_DISABLE,
        MODE_SU_HIDE,
        MODE_SU_SUSPEND,
        MODE_JAILBREAK_DISABLE,
        MODE_DHIZUKU_HIDE,
        MODE_DHIZUKU_SUSPEND,
        MODE_OWNER_HIDE,
        MODE_OWNER_SUSPEND,
        MODE_ISLAND_HIDE,
        MODE_ISLAND_SUSPEND,
        MODE_PRIVAPP_STOP,
        MODE_PRIVAPP_DISABLE
    )
    const val BIOMETRIC_LOGIN = "biometric_login"
    const val APP_THEME = "app_theme"
    const val OLED_DARK = "oled_dark"
    const val DYNAMIC_COLOR = "dynamic_color"
    const val FOLLOW_SYSTEM = "follow_system"
    const val THEME_LIGHT = "theme_light"
    const val THEME_DARK = "theme_dark"
    val APP_THEME_VALUES = listOf(FOLLOW_SYSTEM, THEME_LIGHT, THEME_DARK)
    const val ICON_PACK = "icon_pack"
    const val GRAYSCALE_ICON = "grayscale_icon"
    const val FROZEN_ICON_ALPHA = "frozen_icon_alpha_f"
    const val COMPACT_ICON = "compact_icon"
    const val SYNTHESIZE_ADAPTIVE_ICONS = "synthesize_adaptive_icons"
    const val HOME_ICON_SIZE = "home_icon_size_f"
    const val HOME_FONT_SIZE = "home_font_size_f"
    const val HIDE_HOME_LABELS = "hide_home_labels"
    const val FUZZY_SEARCH = "fuzzy_search"
    const val NINE_KEY_SEARCH = "nine_key"
    const val TILE_ACTION = "tile_action"
    const val ACTION_NONE = "none"
    const val ACTION_FREEZE_ALL = "freeze_all"
    const val ACTION_UNFREEZE_ALL = "unfreeze_all"
    const val ACTION_FREEZE_NON_WHITELISTED = "freeze_non_whitelisted"
    const val ACTION_LOCK = "lock"
    const val ACTION_LOCK_FREEZE = "lock_freeze"
    val TILE_ACTION_VALUES =
        listOf(
            AUTO_FREEZE_AFTER_LOCK,
            ACTION_FREEZE_ALL,
            ACTION_UNFREEZE_ALL,
            ACTION_FREEZE_NON_WHITELISTED,
            ACTION_LOCK,
            ACTION_LOCK_FREEZE
        )
    const val AUTO_FREEZE_AFTER_LOCK = "auto_freeze_after_lock"
    const val AUTO_FREEZE_DELAY = "auto_freeze_delay_f"
    const val AUTO_FREEZE_ON_EXIT = "auto_freeze_on_exit"
    const val AUTO_FREEZE_EXIT_DELAY = "auto_freeze_exit_delay_f"
    const val SKIP_WHILE_CHARGING = "skip_while_charging"
    const val SKIP_FOREGROUND_APP = "skip_foreground_app"
    const val SKIP_NOTIFYING_APP = "skip_notifying_app"
    const val SKIP_PLAYING_MEDIA = "skip_playing_media"
    private const val AUTO_FREEZE_PAUSED_UNTIL = "auto_freeze_paused_until"
    const val AUTO_FREEZE_NEW_APPS = "auto_freeze_new_apps"
    const val NEW_APP_NONE = "none"
    const val NEW_APP_NOTIFY = "notify"
    const val NEW_APP_AUTO = "auto"
    val AUTO_FREEZE_NEW_APP_VALUES = listOf(NEW_APP_NONE, NEW_APP_NOTIFY, NEW_APP_AUTO)
    const val DYNAMIC_SHORTCUT_ACTION = "dynamic_shortcut_action"
    const val FILE_OPENER_ENABLED = "file_opener_enabled"
    const val REMOVE_UNINSTALLED_APPS = "remove_uninstalled_apps"
    const val KILL_METHOD = "kill_method"
    const val KILL_METHOD_AUTO = "auto"
    const val KILL_METHOD_SHIZUKU = "shizuku"
    const val KILL_METHOD_DHIZUKU = "dhizuku"
    const val KILL_METHOD_NONE = "none"
    val KILL_METHOD_VALUES = listOf(
        KILL_METHOD_AUTO,
        KILL_METHOD_SHIZUKU,
        KILL_METHOD_DHIZUKU,
        KILL_METHOD_NONE
    )
    const val KILL_RESTRICT_BACKGROUND = "kill_restrict_background"
    const val KILL_ON_EXTERNAL_LAUNCH = "kill_on_external_launch"
    private const val RESTRICTED_BY_KILL_PKGS = "restricted_by_kill_pkgs"
    private const val KILL_ON_BOOT_PKGS = "kill_on_boot_pkgs"
    private const val EXTRA_KILL_LAUNCH_RULES = "extra_kill_launch_rules"
    private const val FILE_OPENER_RULES = "file_opener_rules"
    val DYNAMIC_SHORTCUT_ACTIONS = listOf(
        ACTION_NONE,
        ACTION_FREEZE_ALL,
        ACTION_UNFREEZE_ALL,
        ACTION_FREEZE_NON_WHITELISTED,
        ACTION_LOCK,
        ACTION_LOCK_FREEZE
    )
    const val WIDGET_TAG_ALL = Int.MIN_VALUE
    const val WIDGET_TAG_PINNED = Int.MIN_VALUE + 1
    private const val KEY_WIDGET_TAG = "widget_tag_"
    private const val KEY_WIDGET_HEADER = "widget_header_"
    private const val KEY_WIDGET_OPACITY = "widget_opacity_"
    const val DEFAULT_WIDGET_OPACITY = 92
    private const val ACTIVE_TAG_ID = "active_tag_id"

    @Volatile
    private var cachedExtraKillRules: Map<String, List<String>>? = null

    @Volatile
    private var cachedFileOpenerRules: Map<String, String>? = null

    private val checkedMap = ConcurrentHashMap<String, AppInfo>()
    private val sp = PreferenceManager.getDefaultSharedPreferences(app)
    val sortBy get() = sp.getString(SORT_BY, SORT_NAME)
    val filterUserApps get() = sp.getBoolean(FILTER_USER_APPS, true)
    val filterSystemApps get() = sp.getBoolean(FILTER_SYSTEM_APPS, false)
    val filterFrozenApps get() = sp.getBoolean(FILTER_FROZEN_APPS, true)
    val filterUnfrozenApps get() = sp.getBoolean(FILTER_UNFROZEN_APPS, true)
    val homeSortBy get() = sp.getString(HOME_SORT_BY, SORT_NAME)!!
    val homeFilterFrozen get() = sp.getBoolean(HOME_FILTER_FROZEN, true)
    val homeFilterUnfrozen get() = sp.getBoolean(HOME_FILTER_UNFROZEN, true)
    val homeFilterWhitelistedOnly get() = sp.getBoolean(HOME_FILTER_WHITELISTED_ONLY, false)
    val workingMode get() = sp.getString(WORKING_MODE, MODE_DEFAULT)!!
    val biometricLogin get() = sp.getBoolean(BIOMETRIC_LOGIN, false)
    val appTheme get() = sp.getString(APP_THEME, FOLLOW_SYSTEM)!!
    val oledDark get() = sp.getBoolean(OLED_DARK, false)
    val dynamicColor get() = sp.getBoolean(DYNAMIC_COLOR, true)
    val iconPack get() = sp.getString(ICON_PACK, ACTION_NONE)!!
    val grayscaleIcon get() = sp.getBoolean(GRAYSCALE_ICON, true)
    val frozenIconAlpha get() = (sp.getFloat(FROZEN_ICON_ALPHA, 70f) / 100f).coerceIn(0.2f, 1f)
    val compactIcon get() = sp.getBoolean(COMPACT_ICON, false)
    val synthesizeAdaptiveIcons get() = sp.getBoolean(SYNTHESIZE_ADAPTIVE_ICONS, false)
    val homeIconSize get() = sp.getFloat(HOME_ICON_SIZE, 56f).coerceIn(36f, 72f)
    val homeFontSize get() = sp.getFloat(HOME_FONT_SIZE, 14f)
    val hideHomeLabels get() = sp.getBoolean(HIDE_HOME_LABELS, false)
    val fuzzySearch get() = sp.getBoolean(FUZZY_SEARCH, false)
    val nineKeySearch get() = sp.getBoolean(NINE_KEY_SEARCH, false)
    val tileAction get() = sp.getString(TILE_ACTION, AUTO_FREEZE_AFTER_LOCK)!!
    var autoFreezeAfterLock
        get() = sp.getBoolean(AUTO_FREEZE_AFTER_LOCK, false)
        set(value) = sp.edit { putBoolean(AUTO_FREEZE_AFTER_LOCK, value) }
    val autoFreezeDelay get() = sp.getFloat(AUTO_FREEZE_DELAY, 0f).toLong()
    val autoFreezeOnExit get() = sp.getBoolean(AUTO_FREEZE_ON_EXIT, false)
    val autoFreezeExitDelaySeconds get() = sp.getFloat(AUTO_FREEZE_EXIT_DELAY, 30f).toLong()
    val skipWhileCharging get() = sp.getBoolean(SKIP_WHILE_CHARGING, false)
    val skipForegroundApp get() = sp.getBoolean(SKIP_FOREGROUND_APP, false)
    val skipNotifyingApp get() = sp.getBoolean(SKIP_NOTIFYING_APP, false)
    val skipPlayingMedia get() = sp.getBoolean(SKIP_PLAYING_MEDIA, false)
    val autoFreezeNewApps get() = sp.getString(AUTO_FREEZE_NEW_APPS, NEW_APP_NONE)!!
    var autoFreezePausedUntil: Long
        get() = sp.getLong(AUTO_FREEZE_PAUSED_UNTIL, 0L)
        set(value) = sp.edit { putLong(AUTO_FREEZE_PAUSED_UNTIL, value) }
    val isAutoFreezePaused: Boolean
        get() {
            val until = autoFreezePausedUntil
            if (until <= 0L) return false
            if (System.currentTimeMillis() < until) return true
            autoFreezePausedUntil = 0L
            return false
        }
    val dynamicShortcutAction get() = sp.getString(DYNAMIC_SHORTCUT_ACTION, ACTION_NONE)!!
    val fileOpenerEnabled get() = sp.getBoolean(FILE_OPENER_ENABLED, false)
    val removeUninstalledApps get() = sp.getBoolean(REMOVE_UNINSTALLED_APPS, false)
    val killMethod get() = sp.getString(KILL_METHOD, KILL_METHOD_AUTO)!!
    val killRestrictBackground get() = sp.getBoolean(KILL_RESTRICT_BACKGROUND, true)
    val killOnExternalLaunch get() = sp.getBoolean(KILL_ON_EXTERNAL_LAUNCH, false)

    private fun getStringSetPref(key: String): Set<String> =
        sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    private fun setStringSetPref(key: String, values: Set<String>) {
        sp.edit {
            if (values.isEmpty()) remove(key)
            else putStringSet(key, values)
        }
    }

    private fun toggleStringSetMember(key: String, value: String, enabled: Boolean) {
        val current = getStringSetPref(key).toMutableSet()
        val changed = if (enabled) current.add(value) else current.remove(value)
        if (changed) setStringSetPref(key, current)
    }

    fun getBackgroundRestrictedPackages(): Set<String> = getStringSetPref(RESTRICTED_BY_KILL_PKGS)

    fun isBackgroundRestrictedByKill(packageName: String): Boolean =
        packageName in getBackgroundRestrictedPackages()

    fun markBackgroundRestrictedByKill(packageName: String, restricted: Boolean) =
        toggleStringSetMember(RESTRICTED_BY_KILL_PKGS, packageName, restricted)

    fun getKillOnBootPackages(): Set<String> = getStringSetPref(KILL_ON_BOOT_PKGS)

    fun isKillOnBoot(packageName: String): Boolean = packageName in getKillOnBootPackages()

    fun setKillOnBoot(packageName: String, enabled: Boolean) {
        if (enabled && packageName == BuildConfig.APPLICATION_ID) return
        toggleStringSetMember(KILL_ON_BOOT_PKGS, packageName, enabled)
        app.setBootKillReceiverEnabled()
    }

    fun setKillOnBootPackages(packages: Collection<String>) {
        val sanitized = packages.filter { it.isNotEmpty() && it != BuildConfig.APPLICATION_ID }.toSet()
        setStringSetPref(KILL_ON_BOOT_PKGS, sanitized)
        app.setBootKillReceiverEnabled(killMethod != KILL_METHOD_NONE && sanitized.isNotEmpty())
    }

    fun getExtraKillOnLaunchRules(): Map<String, List<String>> {
        cachedExtraKillRules?.let { return it }
        val parsed = runCatching {
            val raw = sp.getString(EXTRA_KILL_LAUNCH_RULES, null) ?: return@runCatching emptyMap()
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { triggerPkg ->
                    val arr = json.optJSONArray(triggerPkg) ?: return@forEach
                    val targets = MutableList(arr.length()) { idx -> arr.getString(idx) }
                        .filter { it.isNotEmpty() && it != triggerPkg }
                        .distinct()
                    if (targets.isNotEmpty()) put(triggerPkg, targets)
                }
            }
        }.getOrDefault(emptyMap())
        cachedExtraKillRules = parsed
        return parsed
    }

    private fun saveExtraKillOnLaunchRules(rules: Map<String, List<String>>) {
        val normalized = buildMap {
            rules.forEach { (triggerPkg, targets) ->
                val cleaned = targets.filter { it.isNotEmpty() && it != triggerPkg }.distinct()
                if (cleaned.isNotEmpty()) put(triggerPkg, cleaned)
            }
        }
        cachedExtraKillRules = normalized
        sp.edit {
            if (normalized.isEmpty()) {
                remove(EXTRA_KILL_LAUNCH_RULES)
            } else {
                val obj = JSONObject()
                normalized.forEach { (triggerPkg, cleaned) ->
                    obj.put(triggerPkg, JSONArray(cleaned))
                }
                putString(EXTRA_KILL_LAUNCH_RULES, obj.toString())
            }
        }
    }

    fun getKillOnLaunchTargets(packageName: String): List<String> =
        getAppInfo(packageName)?.killAppsOnLaunch ?: getExtraKillOnLaunchRules()[packageName].orEmpty()

    fun setKillOnLaunchTargets(packageName: String, targets: Collection<String>) {
        val sanitized = targets.filter { it.isNotEmpty() && it != packageName }.distinct()
        val info = getAppInfo(packageName)
        if (info != null) {
            info.killAppsOnLaunch.clear()
            info.killAppsOnLaunch.addAll(sanitized)
            saveApps()
            val extra = getExtraKillOnLaunchRules()
            if (packageName in extra) {
                saveExtraKillOnLaunchRules(extra - packageName)
            }
        } else {
            val updated = getExtraKillOnLaunchRules().toMutableMap()
            if (sanitized.isEmpty()) updated.remove(packageName) else updated[packageName] = sanitized
            saveExtraKillOnLaunchRules(updated)
        }
    }

    /** Fast check used during background monitoring without copying every rule list into a map. */
    fun hasAnyKillOnLaunchRules(): Boolean =
        checkedList.any { it.killAppsOnLaunch.isNotEmpty() } || getExtraKillOnLaunchRules().isNotEmpty()

    fun getAllKillOnLaunchRules(): Map<String, List<String>> = buildMap {
        checkedList.forEach { info ->
            if (info.killAppsOnLaunch.isNotEmpty()) put(info.packageName, info.killAppsOnLaunch.toList())
        }
        getExtraKillOnLaunchRules().forEach { (pkg, targets) ->
            if (pkg !in this && targets.isNotEmpty()) put(pkg, targets)
        }
    }

    private val dir = "${app.filesDir.path}/v1"
    private val appsPath = "$dir/apps.json"
    private val tagsPath = "$dir/tags.json"
    private val shortcutsPath = "$dir/shortcuts.json"
    private val foldersPath = "$dir/folders.json"
    private val shortcutIconsDir = "$dir/shortcut_icons"
    private val customIconsDir = "$dir/custom_icons"

    val checkedList: MutableList<AppInfo> by lazy {
        mutableListOf<AppInfo>().apply {
            runCatching {
                val json = JSONArray(HFiles.read(appsPath))
                for (i in 0 until json.length()) {
                    add(with(json.getJSONObject(i)) {
                        AppInfo(
                            packageName = getString(KEY_PACKAGE),
                            pinned = optBoolean(KEY_PINNED),
                            whitelisted = optBoolean(KEY_WHITELISTED),
                            keepFrozen = optBoolean(KEY_KEEP_FROZEN),
                            tagIdList = optJSONArray(KEY_TAGS)?.let {
                                MutableList(it.length()) { index -> it.getInt(index) }
                            } ?: mutableListOf(optInt(KEY_TAG)),
                            freezeMethod = optString(KEY_FREEZE_METHOD).ifEmpty { null },
                            supportingApps = optJSONArray(KEY_SUPPORTING_APPS)?.let {
                                MutableList(it.length()) { index -> it.getString(index) }
                            } ?: mutableListOf(),
                            killAppsOnLaunch = optJSONArray(KEY_KILL_APPS)?.let {
                                MutableList(it.length()) { index -> it.getString(index) }
                            } ?: mutableListOf(),
                            customLabel = optString(KEY_CUSTOM_LABEL).ifEmpty { null },
                            customIconFile = optString(KEY_CUSTOM_ICON_FILE).ifEmpty { null }
                        ).also { info ->
                            checkedMap[info.packageName] = info
                        }
                    })
                }
            }
        }
    }

    fun isChecked(packageName: String): Boolean {
        checkedList
        return checkedMap.containsKey(packageName)
    }

    fun getAppInfo(packageName: String): AppInfo? {
        checkedList
        return checkedMap[packageName]
    }

    fun addCheckedApp(packageName: String, tagId: Int = activeTagId, saveApps: Boolean = true) {
        if (isChecked(packageName)) return
        val extra = getExtraKillOnLaunchRules()
        val migratedKillTargets = extra[packageName]?.toMutableList() ?: mutableListOf()
        val added = AppInfo(
            packageName = packageName,
            tagIdList = mutableListOf(tagId),
            killAppsOnLaunch = migratedKillTargets
        )
        checkedList.add(added)
        checkedMap[packageName] = added
        if (migratedKillTargets.isNotEmpty()) {
            saveExtraKillOnLaunchRules(extra - packageName)
        }
        if (saveApps) saveApps()
    }

    fun removeCheckedApp(packageName: String, saveApps: Boolean = true) {
        checkedList.removeAll { it.packageName == packageName }
        checkedMap.remove(packageName)
        deleteCustomAppIcon(packageName)
        AppIconCache.evictPackageIcon(packageName)
        var foldersChanged = false
        folders.toList().forEach { folder ->
            if (folder.appPackages.remove(packageName)) {
                foldersChanged = true
                if (folder.totalCount == 0) folders.remove(folder)
            }
        }
        if (foldersChanged) saveFolders()
        if (saveApps) saveApps()
    }

    private fun sanitizeFileKey(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun savePngIcon(folderPath: String, fileName: String, bitmap: Bitmap): String? = runCatching {
        val folder = File(folderPath)
        if (!folder.exists()) folder.mkdirs()
        File(folder, fileName).outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        fileName
    }.getOrNull()

    private fun loadPngIcon(folderPath: String, fileName: String?): Bitmap? {
        if (fileName.isNullOrEmpty()) return null
        val file = File(folderPath, fileName)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun encodePngBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    fun loadCustomAppIconBitmap(packageName: String): Bitmap? =
        loadPngIcon(customIconsDir, getAppInfo(packageName)?.customIconFile)

    fun saveCustomAppIcon(packageName: String, bitmap: Bitmap): String? {
        deleteCustomAppIcon(packageName)
        return savePngIcon(customIconsDir, "${sanitizeFileKey(packageName)}_${System.currentTimeMillis()}.png", bitmap)
    }

    fun deleteCustomAppIcon(packageName: String) {
        getAppInfo(packageName)?.customIconFile?.let { File(customIconsDir, it).delete() }
        File(customIconsDir, "${sanitizeFileKey(packageName)}.png").delete()
    }

    fun updateAppAppearance(
        packageName: String,
        customLabel: String?,
        customIconBitmap: Bitmap? = null,
        resetIconToDefault: Boolean = false
    ) {
        val info = getAppInfo(packageName) ?: return
        val trimmedLabel = customLabel?.trim()?.takeIf {
            it.isNotEmpty() && it != info.originalName.toString()
        }
        info.customLabel = trimmedLabel
        when {
            resetIconToDefault -> {
                deleteCustomAppIcon(packageName)
                info.customIconFile = null
            }
            customIconBitmap != null -> {
                info.customIconFile = saveCustomAppIcon(packageName, customIconBitmap)
            }
        }
        AppIconCache.evictPackageIcon(packageName)
        saveApps()
    }

    fun updateShortcutAppearance(
        id: String,
        newLabel: String,
        newIconBitmap: Bitmap? = null,
        resetIconToDefault: Boolean = false
    ) {
        val shortcut = getShortcut(id) ?: return
        val trimmed = newLabel.trim()
        if (trimmed.isNotEmpty()) shortcut.label = trimmed
        when {
            resetIconToDefault -> {
                shortcut.iconFileName?.let { File(shortcutIconsDir, it).delete() }
                shortcut.iconFileName = null
            }
            newIconBitmap != null -> {
                shortcut.iconFileName?.let { File(shortcutIconsDir, it).delete() }
                shortcut.iconFileName = saveShortcutIcon(id, newIconBitmap)
            }
        }
        AppIconCache.evictShortcutIcon(id)
        saveShortcuts()
    }

    val shortcuts: MutableList<HomeShortcut> by lazy {
        mutableListOf<HomeShortcut>().apply {
            runCatching {
                val json = JSONArray(HFiles.read(shortcutsPath))
                for (i in 0 until json.length()) {
                    with(json.getJSONObject(i)) {
                        val id = getString(KEY_ID)
                        val label = getString(KEY_SHORTCUT_LABEL)
                        val intentUri = getString(KEY_SHORTCUT_INTENT_URI)
                        add(
                            HomeShortcut(
                                id = id,
                                label = label,
                                targetPackage = optString(KEY_SHORTCUT_TARGET_PKG),
                                intentUri = intentUri,
                                shortcutId = optString(KEY_SHORTCUT_ID).ifEmpty { null },
                                tagIdList = optJSONArray(KEY_TAGS)?.let { arr ->
                                    MutableList(arr.length()) { idx -> arr.getInt(idx) }
                                } ?: mutableListOf(defaultTagId),
                                iconFileName = optString(KEY_SHORTCUT_ICON_FILE).ifEmpty { null }
                            )
                        )
                    }
                }
            }
        }
    }

    fun getShortcut(id: String): HomeShortcut? = shortcuts.find { it.id == id }

    fun findShortcut(targetPackage: String, shortcutId: String? = null, intentUri: String? = null): HomeShortcut? =
        when {
            !shortcutId.isNullOrEmpty() -> shortcuts.find {
                it.targetPackage == targetPackage && it.shortcutId == shortcutId
            }
            !intentUri.isNullOrEmpty() -> shortcuts.find { it.intentUri == intentUri }
            else -> null
        }

    fun addShortcut(
        label: String,
        targetPackage: String,
        intentUri: String,
        shortcutId: String? = null,
        icon: Bitmap? = null,
        tagId: Int = activeTagId,
        save: Boolean = true
    ): HomeShortcut {
        findShortcut(targetPackage, shortcutId, intentUri)?.let { existing ->
            if (tagId !in existing.tagIdList) {
                existing.tagIdList.add(tagId)
                if (save) saveShortcuts()
            }
            return existing
        }
        val id = UUID.randomUUID().toString()
        val iconFile = icon?.let { saveShortcutIcon(id, it) }
        return HomeShortcut(
            id = id,
            label = label,
            targetPackage = targetPackage,
            intentUri = intentUri,
            shortcutId = shortcutId,
            tagIdList = mutableListOf(tagId),
            iconFileName = iconFile
        ).also {
            shortcuts.add(it)
            if (save) saveShortcuts()
        }
    }

    fun removeShortcut(id: String, save: Boolean = true) {
        val removed = shortcuts.filter { it.id == id }
        if (shortcuts.removeAll { it.id == id }) {
            removed.forEach { entry ->
                entry.iconFileName?.let { file -> File(shortcutIconsDir, file).delete() }
            }
            AppIconCache.evictShortcutIcon(id)
            var foldersChanged = false
            folders.toList().forEach { folder ->
                if (folder.shortcutIds.remove(id)) {
                    foldersChanged = true
                    if (folder.totalCount == 0) folders.remove(folder)
                }
            }
            if (foldersChanged) saveFolders()
            if (save) saveShortcuts()
        }
    }

    val folders: MutableList<HomeFolder> by lazy {
        mutableListOf<HomeFolder>().apply {
            runCatching {
                val json = JSONArray(HFiles.read(foldersPath))
                for (i in 0 until json.length()) {
                    with(json.getJSONObject(i)) {
                        add(
                            HomeFolder(
                                id = getString(KEY_ID),
                                name = optString(KEY_FOLDER_NAME, app.getString(R.string.folder_default_name)),
                                tagIdList = optJSONArray(KEY_TAGS)?.let { arr ->
                                    MutableList(arr.length()) { idx -> arr.getInt(idx) }
                                } ?: mutableListOf(defaultTagId),
                                appPackages = optJSONArray(KEY_FOLDER_APPS)?.let { arr ->
                                    MutableList(arr.length()) { idx -> arr.getString(idx) }
                                } ?: mutableListOf(),
                                shortcutIds = optJSONArray(KEY_FOLDER_SHORTCUTS)?.let { arr ->
                                    MutableList(arr.length()) { idx -> arr.getString(idx) }
                                } ?: mutableListOf(),
                                pinned = optBoolean(KEY_PINNED)
                            )
                        )
                    }
                }
            }
        }
    }

    fun getFolder(id: String): HomeFolder? = folders.find { it.id == id }

    fun createFolder(
        name: String,
        tagId: Int,
        firstAppPkg: String? = null,
        firstShortcutId: String? = null,
        secondAppPkg: String? = null,
        secondShortcutId: String? = null
    ): HomeFolder = createFolder(
        name = name,
        tagId = tagId,
        appPackages = listOfNotNull(firstAppPkg, secondAppPkg),
        shortcutIds = listOfNotNull(firstShortcutId, secondShortcutId)
    )

    fun createFolder(
        name: String,
        tagId: Int,
        appPackages: Collection<String>,
        shortcutIds: Collection<String> = emptyList()
    ): HomeFolder {
        val apps = appPackages.filter { it.isNotEmpty() }.distinct().toMutableList()
        val scs = shortcutIds.filter { it.isNotEmpty() }.distinct().toMutableList()
        return HomeFolder(
            name = name.trim().ifEmpty { app.getString(R.string.folder_default_name) },
            tagIdList = mutableListOf(tagId),
            appPackages = apps,
            shortcutIds = scs
        ).also {
            folders.add(it)
            saveFolders()
        }
    }

    fun addItemToFolder(folderId: String, appPackage: String? = null, shortcutId: String? = null): Boolean {
        val folder = getFolder(folderId) ?: return false
        var added = false
        if (!appPackage.isNullOrEmpty() && appPackage !in folder.appPackages) {
            folder.appPackages.add(appPackage)
            added = true
        }
        if (!shortcutId.isNullOrEmpty() && shortcutId !in folder.shortcutIds) {
            folder.shortcutIds.add(shortcutId)
            added = true
        }
        if (added) saveFolders()
        return added
    }

    fun addAppsToFolder(folderId: String, appPackages: Collection<String>): Int {
        val folder = getFolder(folderId) ?: return 0
        var addedCount = 0
        appPackages.forEach { pkg ->
            if (pkg.isNotEmpty() && pkg !in folder.appPackages) {
                folder.appPackages.add(pkg)
                addedCount++
            }
        }
        if (addedCount > 0) saveFolders()
        return addedCount
    }

    fun removeItemFromFolder(
        folderId: String,
        appPackage: String? = null,
        shortcutId: String? = null,
        dissolveSingle: Boolean = false
    ) {
        val folder = getFolder(folderId) ?: return
        var changed = false
        if (!appPackage.isNullOrEmpty() && folder.appPackages.remove(appPackage)) changed = true
        if (!shortcutId.isNullOrEmpty() && folder.shortcutIds.remove(shortcutId)) changed = true
        if (!changed) return
        if (folder.totalCount == 0 || (dissolveSingle && folder.totalCount <= 1)) {
            folders.remove(folder)
        }
        saveFolders()
    }

    fun deleteFolder(folderId: String, save: Boolean = true) {
        if (folders.removeAll { it.id == folderId } && save) saveFolders()
    }

    fun saveFolders() {
        if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
        HFiles.write(foldersPath, foldersToJsonArray().toString())
    }

    private fun foldersToJsonArray(): JSONArray = JSONArray().apply {
        folders.forEach { f ->
            put(
                JSONObject()
                    .put(KEY_ID, f.id)
                    .put(KEY_FOLDER_NAME, f.name)
                    .put(KEY_PINNED, f.pinned)
                    .put(KEY_TAGS, JSONArray(f.tagIdList))
                    .put(KEY_FOLDER_APPS, JSONArray(f.appPackages))
                    .put(KEY_FOLDER_SHORTCUTS, JSONArray(f.shortcutIds))
            )
        }
    }

    fun saveShortcutIcon(id: String, bitmap: Bitmap): String? =
        savePngIcon(shortcutIconsDir, "${id}_${System.currentTimeMillis()}.png", bitmap)

    fun loadShortcutIconBitmap(shortcut: HomeShortcut): Bitmap? =
        loadPngIcon(shortcutIconsDir, shortcut.iconFileName)

    fun saveShortcuts() {
        if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
        HFiles.write(shortcutsPath, shortcutsToJsonArray(includeIcons = false).toString())
        HailAppWidgetProvider.updateWidgets(app)
    }

    private fun shortcutsToJsonArray(includeIcons: Boolean): JSONArray = JSONArray().apply {
        shortcuts.forEach { s ->
            put(
                JSONObject()
                    .put(KEY_ID, s.id)
                    .put(KEY_SHORTCUT_LABEL, s.label)
                    .put(KEY_SHORTCUT_TARGET_PKG, s.targetPackage)
                    .put(KEY_SHORTCUT_INTENT_URI, s.intentUri)
                    .put(KEY_TAGS, JSONArray(s.tagIdList))
                    .apply {
                        if (s.shortcutId != null) put(KEY_SHORTCUT_ID, s.shortcutId)
                        if (s.iconFileName != null) put(KEY_SHORTCUT_ICON_FILE, s.iconFileName)
                        if (includeIcons) {
                            loadShortcutIconBitmap(s)?.let { bmp ->
                                put(KEY_SHORTCUT_ICON_B64, encodePngBase64(bmp))
                            }
                        }
                    }
            )
        }
    }

    /**
     * Removes uninstalled [packages] from [checkedList], supporting-app lists, and File Opener rules.
     * Returns true if any persisted state changed.
     */
    fun removeUninstalledPackages(packages: Set<String>): Boolean {
        if (packages.isEmpty()) return false
        val removedApps = checkedList.filter { it.packageName in packages }.map { it.packageName }
        var changed = checkedList.removeAll { it.packageName in packages }
        removedApps.forEach { pkg ->
            checkedMap.remove(pkg)
            deleteCustomAppIcon(pkg)
            AppIconCache.evictPackageIcon(pkg)
        }
        checkedList.forEach { info ->
            if (info.supportingApps.removeAll { it in packages }) changed = true
            if (info.killAppsOnLaunch.removeAll { it in packages }) changed = true
        }
        val extraKill = getExtraKillOnLaunchRules()
        if (extraKill.isNotEmpty()) {
            val prunedExtra = extraKill
                .filterKeys { it !in packages }
                .mapValues { (_, list) -> list.filter { it !in packages } }
                .filterValues { it.isNotEmpty() }
            if (prunedExtra != extraKill) saveExtraKillOnLaunchRules(prunedExtra)
        }
        val existingBoot = getKillOnBootPackages()
        val prunedBoot = existingBoot.filterNot { it in packages }.toSet()
        if (prunedBoot.size != existingBoot.size) setKillOnBootPackages(prunedBoot)
        val existingRules = getFileOpenerRules()
        val filteredRules = existingRules.filterValues { it !in packages }
        if (filteredRules.size != existingRules.size) saveFileOpenerRules(filteredRules)
        var shortcutsChanged = false
        val removedShortcutIds = mutableSetOf<String>()
        shortcuts.toList().forEach { sc ->
            if (sc.targetPackage.isNotEmpty() && sc.targetPackage in packages) {
                removedShortcutIds.add(sc.id)
                removeShortcut(sc.id, false)
                shortcutsChanged = true
            }
        }
        var foldersChanged = false
        folders.toList().forEach { f ->
            var touched = f.appPackages.removeAll { it in packages }
            if (removedShortcutIds.isNotEmpty() && f.shortcutIds.removeAll { it in removedShortcutIds }) {
                touched = true
            }
            if (touched) {
                foldersChanged = true
                if (f.totalCount == 0) folders.remove(f)
            }
        }
        if (changed) saveApps()
        if (shortcutsChanged) saveShortcuts()
        if (foldersChanged) saveFolders()
        return changed || shortcutsChanged || foldersChanged
    }

    /** Removes an uninstalled package when [intent] represents a real uninstall (never an app hide/update). */
    fun handlePackageRemovedBroadcast(intent: Intent): Boolean {
        if (!removeUninstalledApps) return false
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return false
        val action = intent.action
        if (action != Intent.ACTION_PACKAGE_FULLY_REMOVED && action != Intent.ACTION_PACKAGE_REMOVED) return false
        val pkg = intent.data?.schemeSpecificPart ?: return false
        if (!HPackages.isPackageTrulyUninstalled(pkg)) return false
        return removeUninstalledPackages(setOf(pkg))
    }

    /** Removes all currently uninstalled checked apps when enabled or [force] is true. */
    fun pruneUninstalledApps(force: Boolean = false): Boolean {
        if (!force && !removeUninstalledApps) return false
        val removed = checkedList.mapNotNull { info ->
            info.packageName.takeIf { HPackages.isPackageTrulyUninstalled(it) }
        }.toSet()
        return removeUninstalledPackages(removed)
    }

    fun saveApps() {
        if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
        HFiles.write(appsPath, appsToJsonArray().toString())
        HailAppWidgetProvider.updateWidgets(app)
    }

    private fun appsToJsonArray(includeIcons: Boolean = false): JSONArray = JSONArray().apply {
        checkedList.forEach {
            put(
                JSONObject()
                    .put(KEY_PACKAGE, it.packageName)
                    .put(KEY_PINNED, it.pinned)
                    .put(KEY_WHITELISTED, it.whitelisted)
                    .apply { if (it.keepFrozen) put(KEY_KEEP_FROZEN, true) }
                    .put(KEY_TAGS, JSONArray(it.tagIdList))
                    .apply {
                        if (it.freezeMethod != null) put(KEY_FREEZE_METHOD, it.freezeMethod)
                        if (it.supportingApps.isNotEmpty()) put(KEY_SUPPORTING_APPS, JSONArray(it.supportingApps))
                        if (it.killAppsOnLaunch.isNotEmpty()) put(KEY_KILL_APPS, JSONArray(it.killAppsOnLaunch))
                        if (!it.customLabel.isNullOrBlank()) put(KEY_CUSTOM_LABEL, it.customLabel)
                        if (!it.customIconFile.isNullOrEmpty()) put(KEY_CUSTOM_ICON_FILE, it.customIconFile)
                        if (includeIcons && !it.customIconFile.isNullOrEmpty()) {
                            loadPngIcon(customIconsDir, it.customIconFile)?.let { bmp ->
                                put(KEY_CUSTOM_ICON_B64, encodePngBase64(bmp))
                            }
                        }
                    }
            )
        }
    }

    val tagFreezeMethods: MutableMap<Int, String> = mutableMapOf()
    val hiddenHomeTagIds: MutableSet<Int> = mutableSetOf()
    val keepFrozenTagIds: MutableSet<Int> = mutableSetOf()

    val tags: MutableList<Pair<String, Int>> by lazy {
        mutableListOf<Pair<String, Int>>().apply {
            runCatching {
                val json = JSONArray(HFiles.read(tagsPath))
                for (i in 0 until json.length()) {
                    with(json.getJSONObject(i)) {
                        val id = getInt(KEY_ID)
                        add(getString(KEY_TAG) to id)
                        optString(KEY_FREEZE_METHOD).ifEmpty { null }?.let { method ->
                            tagFreezeMethods[id] = method
                        }
                        if (optBoolean(KEY_HIDDEN, false)) hiddenHomeTagIds.add(id)
                        if (optBoolean(KEY_KEEP_FROZEN, false)) keepFrozenTagIds.add(id)
                    }
                }
            }.onFailure {
                add(app.getString(R.string.label_default) to 0)
            }
        }
    }

    /** Tags currently visible in the Home tab bar (always guarantees at least one tag). */
    val visibleHomeTags: List<Pair<String, Int>>
        get() = tags.filterNot { it.second in hiddenHomeTagIds }.ifEmpty { tags }

    val defaultTagId: Int
        get() = if (tags.any { it.second == 0 }) 0 else tags.firstOrNull()?.second ?: 0

    /** Tag ID of the currently open Home tab, falling back to the first visible tag or [defaultTagId]. */
    var activeTagId: Int
        get() {
            val visible = visibleHomeTags
            val fallback = visible.firstOrNull()?.second ?: defaultTagId
            if (!sp.contains(ACTIVE_TAG_ID)) return fallback
            val stored = sp.getInt(ACTIVE_TAG_ID, fallback)
            return if (visible.any { it.second == stored }) stored else fallback
        }
        set(value) = sp.edit { putInt(ACTIVE_TAG_ID, value) }

    fun isTagHiddenFromHome(tagId: Int): Boolean {
        tags
        return tagId in hiddenHomeTagIds
    }

    fun canHideTagFromHome(tagId: Int): Boolean {
        tags
        return tagId in hiddenHomeTagIds || visibleHomeTags.size > 1
    }

    fun setTagHiddenFromHome(tagId: Int, hidden: Boolean, save: Boolean = true): Boolean {
        tags
        if (hidden && !canHideTagFromHome(tagId)) return false
        if (hidden) hiddenHomeTagIds.add(tagId) else hiddenHomeTagIds.remove(tagId)
        if (hidden && sp.getInt(ACTIVE_TAG_ID, defaultTagId) == tagId) {
            visibleHomeTags.firstOrNull()?.second?.let { activeTagId = it }
        }
        if (save) saveTags()
        return true
    }

    fun isTagKeepFrozen(tagId: Int): Boolean {
        tags
        return tagId in keepFrozenTagIds
    }

    fun setTagKeepFrozen(tagId: Int, keepFrozen: Boolean, save: Boolean = true) {
        tags
        if (keepFrozen) keepFrozenTagIds.add(tagId) else keepFrozenTagIds.remove(tagId)
        if (save) saveTags()
    }

    fun generateUniqueTagId(
        tagName: String,
        existingIds: Set<Int> = tags.mapTo(mutableSetOf()) { it.second }
    ): Int {
        var candidate = tagName.hashCode()
        while (candidate == 0 || candidate in existingIds) candidate++
        return candidate
    }

    /** Renames an existing tag while preserving its stable [tagId]. */
    fun renameTag(tagId: Int, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false
        val index = tags.indexOfFirst { it.second == tagId }
        if (index == -1) return false
        if (tags.any { it.first == trimmed && it.second != tagId }) return false
        tags[index] = trimmed to tagId
        saveTags()
        return true
    }

    /** Removes a non-default tag and cleans up references across all checked apps. */
    fun removeTag(tagId: Int, save: Boolean = true): Boolean {
        if (tagId == 0) return false
        if (!tags.removeAll { it.second == tagId }) return false
        tagFreezeMethods.remove(tagId)
        hiddenHomeTagIds.remove(tagId)
        keepFrozenTagIds.remove(tagId)
        checkedList.toList().forEach { info ->
            if (info.tagIdList.remove(tagId) && info.tagIdList.isEmpty()) {
                removeCheckedApp(info.packageName, false)
            }
        }
        var shortcutsChanged = false
        shortcuts.toList().forEach { sc ->
            if (sc.tagIdList.remove(tagId)) {
                shortcutsChanged = true
                if (sc.tagIdList.isEmpty()) removeShortcut(sc.id, false)
            }
        }
        var foldersChanged = false
        folders.toList().forEach { f ->
            if (f.tagIdList.remove(tagId)) {
                foldersChanged = true
                if (f.tagIdList.isEmpty()) folders.remove(f)
            }
        }
        if (save) {
            saveApps()
            if (shortcutsChanged) saveShortcuts()
            if (foldersChanged) saveFolders()
            saveTags()
        }
        return true
    }

    fun getTagFreezeMethod(tagId: Int): String? {
        tags // Ensure tagFreezeMethods is initialized from disk.
        return tagFreezeMethods[tagId]
    }

    fun setTagFreezeMethod(tagId: Int, method: String?) {
        tags
        if (method == null) tagFreezeMethods.remove(tagId) else tagFreezeMethods[tagId] = method
        saveTags()
    }

    fun saveTags() {
        if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
        HFiles.write(tagsPath, tagsToJsonArray().toString())
        HailAppWidgetProvider.updateWidgets(app)
    }

    private fun tagsToJsonArray(): JSONArray = JSONArray().apply {
        tags.forEach {
            put(
                JSONObject()
                    .put(KEY_TAG, it.first)
                    .put(KEY_ID, it.second)
                    .apply {
                        tagFreezeMethods[it.second]?.let { method -> put(KEY_FREEZE_METHOD, method) }
                        if (it.second in hiddenHomeTagIds) put(KEY_HIDDEN, true)
                        if (it.second in keepFrozenTagIds) put(KEY_KEEP_FROZEN, true)
                    }
            )
        }
    }

    fun normalizeMimeType(mimeType: String?): String? =
        mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "*/*" }

    fun getFileOpenerRules(): Map<String, String> {
        cachedFileOpenerRules?.let { return it }
        val parsed = runCatching {
            val raw = sp.getString(FILE_OPENER_RULES, null) ?: return@runCatching emptyMap()
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { key ->
                    val norm = normalizeMimeType(key) ?: return@forEach
                    val pkg = json.optString(key).trim()
                    if (pkg.isNotEmpty()) put(norm, pkg)
                }
            }
        }.getOrDefault(emptyMap())
        cachedFileOpenerRules = parsed
        return parsed
    }

    private fun saveFileOpenerRules(rules: Map<String, String>) {
        cachedFileOpenerRules = rules
        sp.edit {
            if (rules.isEmpty()) remove(FILE_OPENER_RULES)
            else putString(FILE_OPENER_RULES, JSONObject(rules).toString())
        }
    }

    fun getFileOpenerPackage(mimeType: String?): String? {
        val norm = normalizeMimeType(mimeType) ?: return null
        return getFileOpenerRules()[norm]
    }

    fun setFileOpenerRule(mimeType: String?, packageName: String) {
        val norm = normalizeMimeType(mimeType) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        saveFileOpenerRules(getFileOpenerRules() + (norm to pkg))
    }

    fun removeFileOpenerRule(mimeType: String) {
        val norm = normalizeMimeType(mimeType) ?: return
        val updated = getFileOpenerRules()
        if (norm in updated) saveFileOpenerRules(updated - norm)
    }

    fun clearFileOpenerRules() {
        saveFileOpenerRules(emptyMap())
    }

    fun changeAppsSort(sort: String) = sp.edit { putString(SORT_BY, sort) }

    fun changeAppsFilter(filter: String, enabled: Boolean) = sp.edit { putBoolean(filter, enabled) }

    fun changeHomeSort(sort: String) = sp.edit { putString(HOME_SORT_BY, sort) }

    fun changeHomeFilter(filter: String, enabled: Boolean) = sp.edit { putBoolean(filter, enabled) }

    fun pauseAutoFreeze(minutes: Int) {
        autoFreezePausedUntil = System.currentTimeMillis() + minutes * 60_000L
        app.setAutoFreezeService()
    }

    fun resumeAutoFreeze() {
        autoFreezePausedUntil = 0L
        app.setAutoFreezeService()
    }

    fun setWidgetConfig(
        appWidgetId: Int,
        tagId: Int,
        showHeader: Boolean,
        opacity: Int = getWidgetOpacity(appWidgetId)
    ) {
        sp.edit {
            putInt(KEY_WIDGET_TAG + appWidgetId, tagId)
            putBoolean(KEY_WIDGET_HEADER + appWidgetId, showHeader)
            putInt(KEY_WIDGET_OPACITY + appWidgetId, opacity.coerceIn(35, 100))
        }
    }

    fun getWidgetTagId(appWidgetId: Int): Int = sp.getInt(KEY_WIDGET_TAG + appWidgetId, WIDGET_TAG_ALL)

    fun isWidgetShowHeader(appWidgetId: Int): Boolean = sp.getBoolean(KEY_WIDGET_HEADER + appWidgetId, true)

    fun getWidgetOpacity(appWidgetId: Int): Int =
        sp.getInt(KEY_WIDGET_OPACITY + appWidgetId, DEFAULT_WIDGET_OPACITY).coerceIn(35, 100)

    fun removeWidgetConfig(appWidgetId: Int) {
        sp.edit {
            remove(KEY_WIDGET_TAG + appWidgetId)
            remove(KEY_WIDGET_HEADER + appWidgetId)
            remove(KEY_WIDGET_OPACITY + appWidgetId)
        }
    }

    private val backupBooleanDefaults = listOf(
        FILTER_USER_APPS to true,
        FILTER_SYSTEM_APPS to false,
        FILTER_FROZEN_APPS to true,
        FILTER_UNFROZEN_APPS to true,
        HOME_FILTER_FROZEN to true,
        HOME_FILTER_UNFROZEN to true,
        HOME_FILTER_WHITELISTED_ONLY to false,
        BIOMETRIC_LOGIN to false,
        OLED_DARK to false,
        DYNAMIC_COLOR to true,
        GRAYSCALE_ICON to true,
        COMPACT_ICON to false,
        SYNTHESIZE_ADAPTIVE_ICONS to false,
        HIDE_HOME_LABELS to false,
        FUZZY_SEARCH to false,
        NINE_KEY_SEARCH to false,
        AUTO_FREEZE_AFTER_LOCK to false,
        AUTO_FREEZE_ON_EXIT to false,
        SKIP_WHILE_CHARGING to false,
        SKIP_FOREGROUND_APP to false,
        SKIP_NOTIFYING_APP to false,
        SKIP_PLAYING_MEDIA to false,
        FILE_OPENER_ENABLED to false,
        REMOVE_UNINSTALLED_APPS to false,
        KILL_RESTRICT_BACKGROUND to true,
        KILL_ON_EXTERNAL_LAUNCH to false
    )

    private val backupStringDefaults = listOf(
        SORT_BY to SORT_NAME,
        HOME_SORT_BY to SORT_NAME,
        APP_THEME to FOLLOW_SYSTEM,
        ICON_PACK to ACTION_NONE,
        TILE_ACTION to AUTO_FREEZE_AFTER_LOCK,
        AUTO_FREEZE_NEW_APPS to NEW_APP_NONE,
        DYNAMIC_SHORTCUT_ACTION to ACTION_NONE,
        KILL_METHOD to KILL_METHOD_AUTO
    )

    private val backupFloatDefaults = listOf(
        HOME_ICON_SIZE to 56f,
        HOME_FONT_SIZE to 14f,
        FROZEN_ICON_ALPHA to 70f,
        AUTO_FREEZE_DELAY to 0f,
        AUTO_FREEZE_EXIT_DELAY to 30f
    )

    /** Exports full configuration (tags, checked apps with overrides, file opener rules, and settings) as JSON. */
    fun exportBackupJson(): String {
        tags // ensure initialized
        val settingsJson = JSONObject().apply {
            backupBooleanDefaults.forEach { (k, def) -> put(k, sp.getBoolean(k, def)) }
            backupStringDefaults.forEach { (k, def) -> put(k, sp.getString(k, def) ?: def) }
            backupFloatDefaults.forEach { (k, def) -> put(k, sp.getFloat(k, def).toDouble()) }
            put(ACTIVE_TAG_ID, activeTagId)
            put(WORKING_MODE, workingMode)
        }
        return JSONObject()
            .put("version", 2)
            .put("appVersion", VERSION)
            .put("tags", tagsToJsonArray())
            .put("apps", appsToJsonArray(includeIcons = true))
            .put("shortcuts", shortcutsToJsonArray(includeIcons = true))
            .put("folders", foldersToJsonArray())
            .put("fileOpenerRules", JSONObject(getFileOpenerRules()))
            .put("killOnBootPackages", JSONArray(getKillOnBootPackages().sorted()))
            .put("extraKillLaunchRules", JSONObject().apply {
                getExtraKillOnLaunchRules().forEach { (k, v) -> put(k, JSONArray(v)) }
            })
            .put("settings", settingsJson)
            .toString(2)
    }

    /**
     * Imports either a full v2 JSON backup object or a legacy package-name JSON array.
     * Restores tags, checked apps, and safe preferences while leaving active root/owner mode intact.
     */
    fun importBackupJson(jsonText: String): BackupImportResult {
        val trimmed = jsonText.trim()
        if (trimmed.startsWith("[")) {
            val array = JSONArray(trimmed)
            var imported = 0
            for (i in 0 until array.length()) {
                val pkg = array.getString(i)
                if (HPackages.getApplicationInfoOrNull(pkg) != null && !isChecked(pkg)) {
                    addCheckedApp(pkg, defaultTagId, false)
                    imported++
                }
            }
            if (imported > 0) saveApps()
            return BackupImportResult(imported, 0, false)
        }
        val root = JSONObject(trimmed)
        var restoredTags = 0
        root.optJSONArray("tags")?.let { array ->
            val parsedTags = mutableListOf<Pair<String, Int>>()
            val parsedMethods = mutableMapOf<Int, String>()
            val parsedHidden = mutableSetOf<Int>()
            val parsedKeepFrozen = mutableSetOf<Int>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val name = obj.getString(KEY_TAG)
                val id = obj.getInt(KEY_ID)
                if (parsedTags.none { it.second == id }) {
                    parsedTags.add(name to id)
                    obj.optString(KEY_FREEZE_METHOD).ifEmpty { null }?.let { parsedMethods[id] = it }
                    if (obj.optBoolean(KEY_HIDDEN, false)) parsedHidden.add(id)
                    if (obj.optBoolean(KEY_KEEP_FROZEN, false)) parsedKeepFrozen.add(id)
                }
            }
            if (parsedTags.isNotEmpty()) {
                tags.clear()
                tags.addAll(parsedTags)
                tagFreezeMethods.clear()
                tagFreezeMethods.putAll(parsedMethods)
                hiddenHomeTagIds.clear()
                if (parsedHidden.size < parsedTags.size) hiddenHomeTagIds.addAll(parsedHidden)
                keepFrozenTagIds.clear()
                keepFrozenTagIds.addAll(parsedKeepFrozen)
                saveTags()
                restoredTags = parsedTags.size
            }
        }
        var restoredApps = 0
        val validTagIds = tags.mapTo(mutableSetOf()) { it.second }
        val fallbackTagId = defaultTagId
        root.optJSONArray("apps")?.let { array ->
            val importedApps = mutableMapOf<String, AppInfo>()
            checkedList.forEach { importedApps[it.packageName] = it }
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val pkg = obj.getString(KEY_PACKAGE)
                val parsedTagIds = obj.optJSONArray(KEY_TAGS)?.let { arr ->
                    MutableList(arr.length()) { idx -> arr.getInt(idx) }.filter { it in validTagIds }.toMutableList()
                } ?: mutableListOf(fallbackTagId)
                if (parsedTagIds.isEmpty()) parsedTagIds.add(fallbackTagId)
                var iconFile = obj.optString(KEY_CUSTOM_ICON_FILE).ifEmpty { null }
                val iconB64 = obj.optString(KEY_CUSTOM_ICON_B64).ifEmpty { null }
                if (iconB64 != null) {
                    runCatching {
                        val bytes = Base64.decode(iconB64, Base64.DEFAULT)
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) iconFile = saveCustomAppIcon(pkg, bmp)
                    }
                }
                importedApps[pkg] = AppInfo(
                    packageName = pkg,
                    pinned = obj.optBoolean(KEY_PINNED),
                    whitelisted = obj.optBoolean(KEY_WHITELISTED),
                    keepFrozen = obj.optBoolean(KEY_KEEP_FROZEN),
                    tagIdList = parsedTagIds,
                    freezeMethod = obj.optString(KEY_FREEZE_METHOD).ifEmpty { null },
                    supportingApps = obj.optJSONArray(KEY_SUPPORTING_APPS)?.let { arr ->
                        MutableList(arr.length()) { idx -> arr.getString(idx) }.filter { it != pkg }.toMutableList()
                    } ?: mutableListOf(),
                    killAppsOnLaunch = obj.optJSONArray(KEY_KILL_APPS)?.let { arr ->
                        MutableList(arr.length()) { idx -> arr.getString(idx) }.filter { it != pkg }.toMutableList()
                    } ?: mutableListOf(),
                    customLabel = obj.optString(KEY_CUSTOM_LABEL).ifEmpty { null },
                    customIconFile = iconFile
                )
                restoredApps++
            }
            checkedList.clear()
            checkedList.addAll(importedApps.values)
            checkedMap.clear()
            checkedMap.putAll(importedApps)
            AppIconCache.clear()
            saveApps()
        }
        root.optJSONArray("shortcuts")?.let { array ->
            val importedShortcuts = linkedMapOf<String, HomeShortcut>()
            shortcuts.forEach { importedShortcuts[it.id] = it }
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString(KEY_ID).ifEmpty { UUID.randomUUID().toString() }
                val label = obj.optString(KEY_SHORTCUT_LABEL).ifBlank { continue }
                val intentUri = obj.optString(KEY_SHORTCUT_INTENT_URI).ifBlank { continue }
                val targetPkg = obj.optString(KEY_SHORTCUT_TARGET_PKG)
                val parsedTagIds = obj.optJSONArray(KEY_TAGS)?.let { arr ->
                    MutableList(arr.length()) { idx -> arr.getInt(idx) }.filter { it in validTagIds }.toMutableList()
                } ?: mutableListOf(fallbackTagId)
                if (parsedTagIds.isEmpty()) parsedTagIds.add(fallbackTagId)
                var iconFile = obj.optString(KEY_SHORTCUT_ICON_FILE).ifEmpty { null }
                val b64 = obj.optString(KEY_SHORTCUT_ICON_B64).ifEmpty { null }
                if (b64 != null) {
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) iconFile = saveShortcutIcon(id, bmp)
                    }
                }
                importedShortcuts[id] = HomeShortcut(
                    id = id,
                    label = label,
                    targetPackage = targetPkg,
                    intentUri = intentUri,
                    shortcutId = obj.optString(KEY_SHORTCUT_ID).ifEmpty { null },
                    tagIdList = parsedTagIds,
                    iconFileName = iconFile
                )
            }
            shortcuts.clear()
            shortcuts.addAll(importedShortcuts.values)
            AppIconCache.clear()
            saveShortcuts()
        }
        root.optJSONArray("folders")?.let { array ->
            val importedFolders = linkedMapOf<String, HomeFolder>()
            folders.forEach { importedFolders[it.id] = it }
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString(KEY_ID).ifEmpty { UUID.randomUUID().toString() }
                val name = obj.optString(KEY_FOLDER_NAME).ifBlank { app.getString(R.string.folder_default_name) }
                val parsedTagIds = obj.optJSONArray(KEY_TAGS)?.let { arr ->
                    MutableList(arr.length()) { idx -> arr.getInt(idx) }.filter { it in validTagIds }.toMutableList()
                } ?: mutableListOf(fallbackTagId)
                if (parsedTagIds.isEmpty()) parsedTagIds.add(fallbackTagId)
                val apps = obj.optJSONArray(KEY_FOLDER_APPS)?.let { arr ->
                    MutableList(arr.length()) { idx -> arr.getString(idx) }
                } ?: mutableListOf()
                val scs = obj.optJSONArray(KEY_FOLDER_SHORTCUTS)?.let { arr ->
                    MutableList(arr.length()) { idx -> arr.getString(idx) }
                } ?: mutableListOf()
                if (apps.isNotEmpty() || scs.isNotEmpty()) {
                    importedFolders[id] = HomeFolder(
                        id = id,
                        name = name,
                        tagIdList = parsedTagIds,
                        appPackages = apps,
                        shortcutIds = scs,
                        pinned = obj.optBoolean(KEY_PINNED)
                    )
                }
            }
            folders.clear()
            folders.addAll(importedFolders.values)
            saveFolders()
        }
        root.optJSONObject("fileOpenerRules")?.let { obj ->
            val restoredRules = buildMap {
                obj.keys().forEach { key ->
                    val norm = normalizeMimeType(key) ?: return@forEach
                    val pkg = obj.optString(key).trim()
                    if (pkg.isNotEmpty()) put(norm, pkg)
                }
            }
            saveFileOpenerRules(restoredRules)
        }
        root.optJSONArray("killOnBootPackages")?.let { arr ->
            val restoredBoot = MutableList(arr.length()) { idx -> arr.getString(idx) }
            setKillOnBootPackages(restoredBoot)
        }
        root.optJSONObject("extraKillLaunchRules")?.let { obj ->
            val restoredExtra = buildMap {
                obj.keys().forEach { triggerPkg ->
                    val arr = obj.optJSONArray(triggerPkg) ?: return@forEach
                    val targets = MutableList(arr.length()) { idx -> arr.getString(idx) }
                        .filter { it.isNotEmpty() && it != triggerPkg }
                        .distinct()
                    if (targets.isNotEmpty()) put(triggerPkg, targets)
                }
            }
            saveExtraKillOnLaunchRules(restoredExtra)
        }
        var settingsRestored = false
        root.optJSONObject("settings")?.let { s ->
            val currentMode = workingMode
            sp.edit(commit = true) {
                backupBooleanDefaults.forEach { (k, _) ->
                    if (s.has(k)) runCatching { putBoolean(k, s.getBoolean(k)) }
                }
                backupStringDefaults.forEach { (k, _) ->
                    if (s.has(k)) runCatching { putString(k, s.getString(k)) }
                }
                backupFloatDefaults.forEach { (k, _) ->
                    if (s.has(k)) runCatching { putFloat(k, s.getDouble(k).toFloat()) }
                }
                if (s.has(ACTIVE_TAG_ID)) {
                    runCatching { s.getInt(ACTIVE_TAG_ID) }.getOrNull()?.let { tagId ->
                        if (tags.any { it.second == tagId }) putInt(ACTIVE_TAG_ID, tagId)
                    }
                }
                if (currentMode == MODE_DEFAULT && s.has(WORKING_MODE)) {
                    val importedMode = s.optString(WORKING_MODE)
                    if (importedMode in WORKING_MODE_VALUES) putString(WORKING_MODE, importedMode)
                }
            }
            AppIconCache.clear()
            if (workingMode.startsWith(DHIZUKU)) runCatching { HDhizuku.init() }
            app.setAppTheme(appTheme)
            app.setAutoFreezeService()
            app.setFileOpenerEnabled()
            app.setPackageRemovedReceiverEnabled()
            app.setBootKillReceiverEnabled()
            HShortcuts.removeAllDynamicShortcuts()
            HShortcuts.addDynamicShortcutAction(dynamicShortcutAction)
            HailAppWidgetProvider.updateWidgets(app)
            settingsRestored = true
        }
        return BackupImportResult(restoredApps, restoredTags, settingsRestored)
    }
}