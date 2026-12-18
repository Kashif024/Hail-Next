package com.hailnext.app.utils

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.Xml
import androidx.core.content.IntentCompat
import androidx.core.content.getSystemService
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.hailnext.app.BuildConfig
import com.hailnext.app.R
import com.hailnext.app.app.AppManager
import com.hailnext.app.app.HailData
import com.hailnext.app.app.HomeShortcut
import org.xmlpull.v1.XmlPullParser

/**
 * Discovers, extracts, and launches Android app sub-shortcuts (static XML & LauncherApps)
 * and external ACTION_CREATE_SHORTCUT providers for Hail Next Home tabs.
 */
object AppShortcutCatalog {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val META_SHORTCUTS = "android.app.shortcuts"
    private const val EXTRA_PIN_ITEM_REQUEST = "android.content.pm.extra.PIN_ITEM_REQUEST"
    private const val MAX_ICON_PX = 192

    data class DiscoveredSubShortcut(
        val packageName: String,
        val appLabel: String,
        val shortcutId: String,
        val label: String,
        val intent: Intent,
        val icon: Bitmap?,
        val isDynamic: Boolean = false
    ) {
        val stableKey: String get() = "$packageName:$shortcutId"
    }

    data class ShortcutCreatorEntry(
        val packageName: String,
        val className: String,
        val label: String,
        val appLabel: String,
        val resolveInfo: ResolveInfo
    ) {
        val stableKey: String get() = "$packageName/$className"
    }

    data class ParsedShortcutResult(
        val label: String,
        val targetPackage: String,
        val intent: Intent,
        val shortcutId: String? = null,
        val icon: Bitmap? = null
    )

    enum class LaunchOutcome { LAUNCHED, NOT_INSTALLED, PERMISSION_DENIED, FAILED }

    data class ShortcutLaunchResult(
        val outcome: LaunchOutcome,
        val unfrozenChanged: Boolean = false
    )

    /** Fast check used on Home long-press to decide whether to show "App shortcuts". */
    @SuppressLint("InlinedApi")
    @Suppress("DEPRECATION")
    fun hasShortcutsForPackage(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val createIntent = Intent(Intent.ACTION_CREATE_SHORTCUT).setPackage(packageName)
        val createFlags = if (HTarget.N) {
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            PackageManager.GET_DISABLED_COMPONENTS or PackageManager.GET_UNINSTALLED_PACKAGES
        }
        val creators = runCatching {
            if (HTarget.T) {
                pm.queryIntentActivities(createIntent, PackageManager.ResolveInfoFlags.of(createFlags.toLong()))
            } else {
                pm.queryIntentActivities(createIntent, createFlags)
            }
        }.getOrDefault(emptyList())
        if (creators.any { it.activityInfo?.exported == true && it.activityInfo?.packageName != BuildConfig.APPLICATION_ID }) {
            return true
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
        val metaFlags = createFlags or PackageManager.GET_META_DATA
        val launchers = runCatching {
            if (HTarget.T) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(metaFlags.toLong()))
            } else {
                pm.queryIntentActivities(launcherIntent, metaFlags)
            }
        }.getOrDefault(emptyList())
        if (launchers.any { (it.activityInfo?.metaData?.getInt(META_SHORTCUTS, 0) ?: 0) != 0 }) {
            return true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            val launcherApps = context.getSystemService<LauncherApps>()
            if (launcherApps?.hasShortcutHostPermission() == true) {
                val query = LauncherApps.ShortcutQuery()
                    .setPackage(packageName)
                    .setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    )
                val list = runCatching { launcherApps.getShortcuts(query, Process.myUserHandle()) }.getOrNull()
                if (!list.isNullOrEmpty()) return true
            }
        }
        return false
    }

    /** Loads static XML sub-shortcuts (and dynamic LauncherApps shortcuts if host permission exists). */
    @SuppressLint("InlinedApi")
    @Suppress("DEPRECATION")
    fun loadSubShortcuts(context: Context, packageFilter: String? = null): List<DiscoveredSubShortcut> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).apply {
            if (!packageFilter.isNullOrBlank()) setPackage(packageFilter)
        }
        val flags = (if (HTarget.N) {
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            PackageManager.GET_DISABLED_COMPONENTS or PackageManager.GET_UNINSTALLED_PACKAGES
        }) or PackageManager.GET_META_DATA

        val resolveInfos = runCatching {
            if (HTarget.T) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                pm.queryIntentActivities(launcherIntent, flags)
            }
        }.getOrDefault(emptyList())

        val results = linkedMapOf<String, DiscoveredSubShortcut>()
        val parsedXmlKeys = mutableSetOf<String>()

        resolveInfos.forEach { ri ->
            val ai = ri.activityInfo ?: return@forEach
            val pkg = ai.packageName ?: return@forEach
            if (pkg == BuildConfig.APPLICATION_ID) return@forEach
            val resId = ai.metaData?.getInt(META_SHORTCUTS, 0) ?: 0
            if (resId == 0) return@forEach
            val xmlKey = "$pkg:$resId"
            if (!parsedXmlKeys.add(xmlKey)) return@forEach

            val appInfo = ai.applicationInfo ?: return@forEach
            val appLabel = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg)
            val appRes = runCatching { pm.getResourcesForApplication(appInfo) }.getOrNull() ?: return@forEach
            parseStaticShortcutsXml(appRes, resId, pkg, appLabel).forEach { entry ->
                if (entry.stableKey !in results) results[entry.stableKey] = entry
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            val launcherApps = context.getSystemService<LauncherApps>()
            if (launcherApps?.hasShortcutHostPermission() == true) {
                val query = LauncherApps.ShortcutQuery().apply {
                    if (!packageFilter.isNullOrBlank()) setPackage(packageFilter)
                    setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    )
                }
                val hostShortcuts = runCatching {
                    launcherApps.getShortcuts(query, Process.myUserHandle())
                }.getOrNull().orEmpty()
                val densityDpi = context.resources.displayMetrics.densityDpi
                hostShortcuts.forEach { si ->
                    if (!si.isEnabled) return@forEach
                    val pkg = si.`package`
                    if (pkg == BuildConfig.APPLICATION_ID) return@forEach
                    val targetIntent = si.intent ?: si.intents?.lastOrNull() ?: return@forEach
                    val appLabel = runCatching {
                        HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(pm)?.toString()
                    }.getOrNull() ?: pkg
                    val label = si.shortLabel?.toString()?.takeIf { it.isNotBlank() }
                        ?: si.longLabel?.toString()?.takeIf { it.isNotBlank() }
                        ?: si.id
                    val iconBmp = runCatching {
                        launcherApps.getShortcutIconDrawable(si, densityDpi)
                    }.getOrNull()?.let { drawableToBitmap(it, MAX_ICON_PX) }
                    val item = DiscoveredSubShortcut(
                        packageName = pkg,
                        appLabel = appLabel,
                        shortcutId = si.id,
                        label = label,
                        intent = targetIntent,
                        icon = iconBmp,
                        isDynamic = si.isDynamic || si.isPinned
                    )
                    // Prefer dynamic icon/label if richer, or add if new.
                    if (si.isDynamic || item.stableKey !in results) {
                        results[item.stableKey] = item
                    }
                }
            }
        }

        return results.values.sortedWith(
            compareBy<DiscoveredSubShortcut> { it.appLabel.lowercase() }
                .thenBy { it.label.lowercase() }
        )
    }

    /** Lists exported ACTION_CREATE_SHORTCUT provider activities (excluding Hail Next). */
    @SuppressLint("InlinedApi")
    @Suppress("DEPRECATION")
    fun loadShortcutCreators(context: Context, packageFilter: String? = null): List<ShortcutCreatorEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_CREATE_SHORTCUT).apply {
            if (!packageFilter.isNullOrBlank()) setPackage(packageFilter)
        }
        val flags = if (HTarget.N) {
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            PackageManager.GET_DISABLED_COMPONENTS or PackageManager.GET_UNINSTALLED_PACKAGES
        }
        val infos = runCatching {
            if (HTarget.T) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                pm.queryIntentActivities(intent, flags)
            }
        }.getOrDefault(emptyList())

        val seen = mutableSetOf<String>()
        return infos.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (!ai.exported) return@mapNotNull null
            val pkg = ai.packageName ?: return@mapNotNull null
            if (pkg == BuildConfig.APPLICATION_ID) return@mapNotNull null
            val cls = ai.name ?: return@mapNotNull null
            val key = "$pkg/$cls"
            if (!seen.add(key)) return@mapNotNull null
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(cls)
                .ifBlank { ai.applicationInfo?.loadLabel(pm)?.toString() ?: pkg }
            val appLabel = runCatching { ai.applicationInfo?.loadLabel(pm)?.toString() }.getOrNull() ?: pkg
            ShortcutCreatorEntry(
                packageName = pkg,
                className = cls,
                label = label,
                appLabel = appLabel,
                resolveInfo = ri
            )
        }.sortedWith(
            compareBy<ShortcutCreatorEntry> { it.label.lowercase() }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    /** Extracts shortcut intent, label, target package, and bitmap icon from a CREATE_SHORTCUT result. */
    @Suppress("DEPRECATION")
    fun extractShortcutFromResult(
        context: Context,
        creatorPkg: String?,
        data: Intent?
    ): ParsedShortcutResult? {
        data ?: return null
        val pm = context.packageManager

        if (HTarget.O) {
            val pinReq = runCatching {
                IntentCompat.getParcelableExtra(data, EXTRA_PIN_ITEM_REQUEST, LauncherApps.PinItemRequest::class.java)
            }.getOrNull()
            val si: ShortcutInfo? = pinReq?.takeIf {
                it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT
            }?.shortcutInfo
            if (si != null) {
                val targetIntent = si.intent ?: si.intents?.lastOrNull()
                if (targetIntent != null) {
                    val label = si.shortLabel?.toString()?.takeIf { it.isNotBlank() }
                        ?: si.longLabel?.toString()?.takeIf { it.isNotBlank() }
                        ?: si.id
                    val pkg = resolveTargetPackage(pm, targetIntent, si.`package`.ifEmpty { creatorPkg })
                    val bmp = runCatching {
                        val la = context.getSystemService<LauncherApps>()
                        la?.getShortcutIconDrawable(si, context.resources.displayMetrics.densityDpi)
                    }.getOrNull()?.let { drawableToBitmap(it, MAX_ICON_PX) }
                        ?: loadFallbackPackageBitmap(context, pkg.ifEmpty { creatorPkg })
                    return ParsedShortcutResult(
                        label = label,
                        targetPackage = pkg,
                        intent = targetIntent,
                        shortcutId = si.id,
                        icon = bmp
                    )
                }
            }
        }

        val shortcutIntent = IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)
            ?: return null
        val targetPackage = resolveTargetPackage(pm, shortcutIntent, creatorPkg)
        val rawName = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.trim()?.takeIf { it.isNotEmpty() }
        val label = rawName ?: targetPackage.takeIf { it.isNotEmpty() }?.let { pkg ->
            runCatching { HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(pm)?.toString() }.getOrNull()
        } ?: context.getString(R.string.app_name)

        var iconBitmap = IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_ICON, Bitmap::class.java)
            ?.let { normalizeBitmapSize(it) }

        if (iconBitmap == null) {
            val iconRes = IntentCompat.getParcelableExtra(
                data,
                Intent.EXTRA_SHORTCUT_ICON_RESOURCE,
                Intent.ShortcutIconResource::class.java
            )
            if (iconRes != null) {
                iconBitmap = loadShortcutIconResource(pm, iconRes)
            }
        }
        if (iconBitmap == null) {
            iconBitmap = loadFallbackPackageBitmap(context, targetPackage.ifEmpty { creatorPkg })
        }

        return ParsedShortcutResult(
            label = label,
            targetPackage = targetPackage,
            intent = shortcutIntent,
            shortcutId = null,
            icon = iconBitmap
        )
    }

    /** Launches [shortcut], automatically unfreezing [HomeShortcut.targetPackage] & its supporting apps if frozen. */
    @Suppress("DEPRECATION")
    fun launchShortcut(context: Context, shortcut: HomeShortcut): ShortcutLaunchResult {
        val targetPkg = shortcut.targetPackage
        var changed = false
        if (targetPkg.isNotEmpty()) {
            if (HPackages.getApplicationInfoOrNull(targetPkg) == null) {
                return ShortcutLaunchResult(LaunchOutcome.NOT_INSTALLED)
            }
            val prep = AppManager.prepareForExternalLaunch(targetPkg)
            if (prep.permissionDenied) {
                return ShortcutLaunchResult(LaunchOutcome.PERMISSION_DENIED, prep.changed)
            }
            changed = prep.changed
        }

        if (shortcut.shortcutId != null && targetPkg.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            val launcherApps = context.getSystemService<LauncherApps>()
            if (launcherApps?.hasShortcutHostPermission() == true) {
                val started = runCatching {
                    launcherApps.startShortcut(targetPkg, shortcut.shortcutId, null, null, Process.myUserHandle())
                    true
                }.getOrDefault(false)
                if (started) return ShortcutLaunchResult(LaunchOutcome.LAUNCHED, changed)
            }
        }

        val intent = runCatching {
            Intent.parseUri(shortcut.intentUri, Intent.URI_INTENT_SCHEME)
        }.getOrNull()?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ShortcutLaunchResult(LaunchOutcome.FAILED, changed)

        return try {
            context.startActivity(intent)
            ShortcutLaunchResult(LaunchOutcome.LAUNCHED, changed)
        } catch (_: SecurityException) {
            ShortcutLaunchResult(LaunchOutcome.PERMISSION_DENIED, changed)
        } catch (_: ActivityNotFoundException) {
            ShortcutLaunchResult(LaunchOutcome.FAILED, changed)
        } catch (_: Throwable) {
            ShortcutLaunchResult(LaunchOutcome.FAILED, changed)
        }
    }

    fun drawableToBitmap(drawable: Drawable, targetPx: Int = MAX_ICON_PX): Bitmap {
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(targetPx) ?: targetPx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(targetPx) ?: targetPx
        val sizeW = if (w < 64) targetPx else w
        val sizeH = if (h < 64) targetPx else h
        return createBitmap(sizeW, sizeH).also { bmp ->
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, sizeW, sizeH)
            drawable.draw(canvas)
        }
    }

    private fun parseStaticShortcutsXml(
        res: Resources,
        xmlResId: Int,
        pkg: String,
        appLabel: String
    ): List<DiscoveredSubShortcut> {
        val out = mutableListOf<DiscoveredSubShortcut>()
        val parser = runCatching { res.getXml(xmlResId) }.getOrNull() ?: return out
        try {
            val xml = parser
            var event = xml.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && xml.name == "shortcut") {
                    val shortcutDepth = xml.depth
                    val enabled = xml.getAttributeBooleanValue(ANDROID_NS, "enabled", true)
                    val shortcutId = readAttrString(res, xml, "shortcutId")
                    val shortLabel = readAttrString(res, xml, "shortcutShortLabel")
                        ?: readAttrString(res, xml, "shortcutLongLabel")
                        ?: shortcutId
                    val iconResId = xml.getAttributeResourceValue(ANDROID_NS, "icon", 0)
                    var lastIntent: Intent? = null

                    event = xml.next()
                    while (!(event == XmlPullParser.END_TAG && xml.depth == shortcutDepth) &&
                        event != XmlPullParser.END_DOCUMENT
                    ) {
                        if (event == XmlPullParser.START_TAG && xml.name == "intent") {
                            val intentDepth = xml.depth
                            val rawPkg = readAttrString(res, xml, "targetPackage")
                            val rawCls = readAttrString(res, xml, "targetClass")
                            val rawAct = readAttrString(res, xml, "action")
                            val parsed = runCatching {
                                Intent.parseIntent(res, xml, Xml.asAttributeSet(xml))
                            }.getOrNull()
                            while (!(xml.eventType == XmlPullParser.END_TAG && xml.depth == intentDepth) &&
                                xml.eventType != XmlPullParser.END_DOCUMENT
                            ) {
                                xml.next()
                            }
                            if (parsed != null) {
                                if (parsed.component == null && !rawCls.isNullOrBlank()) {
                                    val targetPkg = rawPkg?.takeIf { it.isNotBlank() } ?: pkg
                                    val resolvedCls = if (rawCls.startsWith(".")) targetPkg + rawCls else rawCls
                                    parsed.component = ComponentName(targetPkg, resolvedCls)
                                }
                                if (parsed.action == null && !rawAct.isNullOrBlank()) {
                                    parsed.action = rawAct
                                }
                                if (parsed.component == null && parsed.`package`.isNullOrBlank()) {
                                    parsed.`package` = rawPkg?.takeIf { it.isNotBlank() } ?: pkg
                                }
                                lastIntent = parsed
                            }
                        }
                        event = xml.next()
                    }

                    if (enabled && !shortcutId.isNullOrBlank() && !shortLabel.isNullOrBlank() && lastIntent != null) {
                        val bmp = if (iconResId != 0) {
                            runCatching { ResourcesCompat.getDrawable(res, iconResId, null) }
                                .getOrNull()?.let { drawableToBitmap(it, MAX_ICON_PX) }
                        } else null
                        out.add(
                            DiscoveredSubShortcut(
                                packageName = pkg,
                                appLabel = appLabel,
                                shortcutId = shortcutId,
                                label = shortLabel,
                                intent = lastIntent,
                                icon = bmp,
                                isDynamic = false
                            )
                        )
                    }
                }
                event = xml.next()
            }
        } finally {
            runCatching { parser.close() }
        }
        return out
    }

    private fun readAttrString(res: Resources, parser: XmlResourceParser, attrName: String): String? {
        val resId = parser.getAttributeResourceValue(ANDROID_NS, attrName, 0)
        if (resId != 0) {
            return runCatching { res.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
        }
        return parser.getAttributeValue(ANDROID_NS, attrName)?.takeIf { it.isNotBlank() }
    }

    @Suppress("DEPRECATION")
    private fun resolveTargetPackage(pm: PackageManager, intent: Intent, creatorPkg: String?): String {
        intent.component?.packageName?.takeIf { it.isNotBlank() }?.let { return it }
        intent.`package`?.takeIf { it.isNotBlank() }?.let { return it }
        val resolved = runCatching {
            if (HTarget.T) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()?.activityInfo?.packageName
        if (!resolved.isNullOrBlank() && resolved != "android") return resolved
        // Only treat creatorPkg as owner when the intent has no generic external URI (e.g.tel/http).
        return creatorPkg?.takeIf {
            it.isNotBlank() && intent.data == null &&
                intent.action != Intent.ACTION_VIEW &&
                intent.action != Intent.ACTION_CALL &&
                intent.action != Intent.ACTION_DIAL &&
                intent.action != Intent.ACTION_SENDTO
        }.orEmpty()
    }

    @SuppressLint("DiscouragedApi")
    @Suppress("DEPRECATION")
    private fun loadShortcutIconResource(pm: PackageManager, iconRes: Intent.ShortcutIconResource): Bitmap? =
        runCatching {
            val res = pm.getResourcesForApplication(iconRes.packageName)
            val id = res.getIdentifier(iconRes.resourceName, null, iconRes.packageName)
                .takeIf { it != 0 }
                ?: res.getIdentifier(iconRes.resourceName, "drawable", iconRes.packageName)
            if (id != 0) {
                ResourcesCompat.getDrawable(res, id, null)?.let { drawableToBitmap(it, MAX_ICON_PX) }
            } else null
        }.getOrNull()

    private fun loadFallbackPackageBitmap(context: Context, packageName: String?): Bitmap? {
        if (packageName.isNullOrBlank()) return null
        val appInfo = HPackages.getApplicationInfoOrNull(packageName) ?: return null
        return runCatching {
            AppIconCache.getOrLoadBitmap(context, appInfo, HPackages.myUserId, MAX_ICON_PX)
        }.getOrNull()
    }

    private fun normalizeBitmapSize(bitmap: Bitmap): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        return when {
            maxSide > MAX_ICON_PX -> {
                val scale = MAX_ICON_PX.toFloat() / maxSide
                bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1))
            }
            maxSide in 1 until 96 -> {
                val scale = 128f / maxSide
                bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1))
            }
            else -> bitmap
        }
    }
}
