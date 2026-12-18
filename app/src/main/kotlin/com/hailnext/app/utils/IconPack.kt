package com.hailnext.app.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.core.content.res.ResourcesCompat
import com.hailnext.app.HailApp.Companion.app
import com.hailnext.app.app.HailData
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.Calendar

object IconPack {
    data class IconPackInfo(
        val packageName: String,
        val label: String,
        val icon: Drawable?
    )

    data class IconPackDrawable(
        val resourceName: String,
        val resId: Int
    )

    private data class PackFilterCache(
        val packPackage: String,
        val exactMap: Map<String, String>,
        val packageMap: Map<String, String>,
        val calendarExactMap: Map<String, String>,
        val calendarPkgMap: Map<String, String>
    )

    @Volatile
    private var cachedFilter: PackFilterCache? = null

    private val themeCategories = listOf(
        "com.anddoes.launcher.THEME",
        "com.novalauncher.THEME",
        "org.adw.launcher.THEMES",
        "com.fede.launcher.THEME_ICONPACK",
        "ginlemon.smartlauncher.THEMELIST"
    )

    fun clearCache() {
        cachedFilter = null
    }

    fun loadIcon(packageName: String, targetPx: Int = 192): Bitmap? =
        loadIconDrawable(packageName)?.let { AppShortcutCatalog.drawableToBitmap(it, targetPx) }

    /** Loads the selected global icon pack drawable (supporting PNG, Vector, and Adaptive drawables). */
    @SuppressLint("DiscouragedApi")
    @Suppress("DEPRECATION")
    fun loadIconDrawable(packageName: String): Drawable? = runCatching {
        val packPkg = HailData.iconPack
        if (packPkg.isBlank() || packPkg == HailData.ACTION_NONE) return null
        val resources = app.packageManager.getResourcesForApplication(packPkg)
        val filter = getOrLoadFilterCache(resources, packPkg)

        val launchComp = app.packageManager.getLaunchIntentForPackage(packageName)?.component
        val candidates = buildList {
            if (launchComp != null) {
                val cls = launchComp.className
                add("${launchComp.packageName}/$cls")
                if (cls.startsWith("${launchComp.packageName}.")) {
                    add("${launchComp.packageName}/${cls.removePrefix(launchComp.packageName)}")
                }
            }
        }

        val day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        val calPrefix = candidates.firstNotNullOfOrNull { filter.calendarExactMap[it] }
            ?: filter.calendarPkgMap[packageName]
        val drawableName = if (calPrefix != null) {
            "$calPrefix$day"
        } else {
            candidates.firstNotNullOfOrNull { filter.exactMap[it] } ?: filter.packageMap[packageName]
        } ?: return null

        val resId = resources.getIdentifier(drawableName, "drawable", packPkg)
        if (resId == 0) return null
        ResourcesCompat.getDrawable(resources, resId, null)
    }.getOrNull()

    /** Lists installed Nova/Apex/ADW compatible icon packs sorted by display name. */
    @Suppress("DEPRECATION")
    fun getInstalledIconPacks(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        val seen = linkedMapOf<String, IconPackInfo>()
        themeCategories.forEach { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val resolved = runCatching {
                if (HTarget.T) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    pm.queryIntentActivities(intent, 0)
                }
            }.getOrDefault(emptyList())
            resolved.forEach { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@forEach
                if (pkg !in seen) {
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull() ?: pkg
                    val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                    seen[pkg] = IconPackInfo(packageName = pkg, label = label, icon = icon)
                }
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    /** Enumerates browsable drawable entries from [packPackage]'s drawable.xml (falling back to appfilter.xml). */
    @SuppressLint("DiscouragedApi")
    fun listPackIcons(context: Context, packPackage: String): List<IconPackDrawable> {
        val res = runCatching { context.packageManager.getResourcesForApplication(packPackage) }.getOrNull()
            ?: return emptyList()
        val seenNames = linkedSetOf<String>()
        val results = mutableListOf<IconPackDrawable>()

        fun addDrawableName(raw: String?) {
            val drawableName = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return
            if (seenNames.add(drawableName)) {
                val resId = res.getIdentifier(drawableName, "drawable", packPackage)
                if (resId != 0) {
                    results.add(IconPackDrawable(resourceName = drawableName, resId = resId))
                }
            }
        }

        parseFilterOrDrawableXml(res, packPackage, "drawable") { parser ->
            if (parser.name == "item") {
                addDrawableName(parser.getAttributeValue(null, "drawable"))
            }
        }
        if (results.isEmpty()) {
            parseFilterOrDrawableXml(res, packPackage, "appfilter") { parser ->
                if (parser.name == "item") {
                    addDrawableName(parser.getAttributeValue(null, "drawable"))
                }
            }
        }
        return results
    }

    fun loadPackDrawableBitmap(
        context: Context,
        packPackage: String,
        resId: Int,
        targetPx: Int = 192
    ): Bitmap? = runCatching {
        val res = context.packageManager.getResourcesForApplication(packPackage)
        ResourcesCompat.getDrawable(res, resId, null)?.let {
            AppShortcutCatalog.drawableToBitmap(it, targetPx)
        }
    }.getOrNull()

    private fun getOrLoadFilterCache(resources: Resources, packPkg: String): PackFilterCache {
        cachedFilter?.takeIf { it.packPackage == packPkg }?.let { return it }
        synchronized(this) {
            cachedFilter?.takeIf { it.packPackage == packPkg }?.let { return it }
            val exactMap = hashMapOf<String, String>()
            val pkgMap = hashMapOf<String, String>()
            val calExactMap = hashMapOf<String, String>()
            val calPkgMap = hashMapOf<String, String>()

            parseFilterOrDrawableXml(resources, packPkg, "appfilter") { parser ->
                val tag = parser.name
                if (tag != "item" && tag != "calendar") return@parseFilterOrDrawableXml
                val componentRaw = readAttrByName(parser, "component") ?: return@parseFilterOrDrawableXml
                val inner = componentRaw.removePrefix("ComponentInfo{").removeSuffix("}").trim()
                val slash = inner.indexOf('/')
                if (slash <= 0) return@parseFilterOrDrawableXml
                val pkg = inner.substring(0, slash)
                val cls = inner.substring(slash + 1)
                val fullKey = if (cls.startsWith(".")) "$pkg/$pkg$cls" else inner

                if (tag == "item") {
                    val drawable = readAttrByName(parser, "drawable") ?: return@parseFilterOrDrawableXml
                    if (inner !in exactMap) exactMap[inner] = drawable
                    if (fullKey !in exactMap) exactMap[fullKey] = drawable
                    if (pkg !in pkgMap) pkgMap[pkg] = drawable
                } else {
                    val prefix = readAttrByName(parser, "prefix") ?: return@parseFilterOrDrawableXml
                    if (inner !in calExactMap) calExactMap[inner] = prefix
                    if (fullKey !in calExactMap) calExactMap[fullKey] = prefix
                    if (pkg !in calPkgMap) calPkgMap[pkg] = prefix
                }
            }

            return PackFilterCache(
                packPackage = packPkg,
                exactMap = exactMap,
                packageMap = pkgMap,
                calendarExactMap = calExactMap,
                calendarPkgMap = calPkgMap
            ).also { cachedFilter = it }
        }
    }

    private fun readAttrByName(parser: XmlPullParser, name: String): String? {
        parser.getAttributeValue(null, name)?.takeIf { it.isNotBlank() }?.let { return it }
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i) == name) {
                return parser.getAttributeValue(i)?.takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    @SuppressLint("DiscouragedApi")
    private inline fun parseFilterOrDrawableXml(
        resources: Resources,
        packPkg: String,
        baseName: String,
        onStartTag: (XmlPullParser) -> Unit
    ) {
        val xmlId = resources.getIdentifier(baseName, "xml", packPkg)
        if (xmlId != 0) {
            val parser = runCatching { resources.getXml(xmlId) }.getOrNull()
            if (parser != null) {
                try {
                    walkStartTags(parser, onStartTag)
                } finally {
                    runCatching { parser.close() }
                }
                return
            }
        }

        val rawId = resources.getIdentifier(baseName, "raw", packPkg)
        if (rawId != 0) {
            runCatching {
                resources.openRawResource(rawId).use { stream ->
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    parser.setInput(stream, null)
                    walkStartTags(parser, onStartTag)
                }
            }
            return
        }

        runCatching {
            resources.assets.open("$baseName.xml").use { stream ->
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(stream, null)
                walkStartTags(parser, onStartTag)
            }
        }
    }

    private inline fun walkStartTags(parser: XmlPullParser, onStartTag: (XmlPullParser) -> Unit) {
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                runCatching { onStartTag(parser) }
            }
            event = parser.next()
        }
    }
}
