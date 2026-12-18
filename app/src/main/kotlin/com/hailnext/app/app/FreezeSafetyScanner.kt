package com.hailnext.app.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.core.content.getSystemService
import com.hailnext.app.BuildConfig
import com.hailnext.app.utils.HPackages
import com.hailnext.app.utils.HTarget
import com.rosan.dhizuku.api.Dhizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator

/**
 * Scans installed user and system packages and classifies how safely each app
 * can be frozen based on active Android roles, package privileges, and curated rules.
 */
object FreezeSafetyScanner {
    enum class SafetyLevel { SAFE, CAUTION, CRITICAL }

    data class ScanEntry(
        val packageName: String,
        val label: String,
        val appInfo: ApplicationInfo,
        val isSystem: Boolean,
        val safety: SafetyLevel,
        val reason: String,
        val activeFreezeAction: String?,
        val inHail: Boolean
    ) {
        val isFrozen: Boolean get() = activeFreezeAction != null
    }

    private data class ScanEnvironment(
        val launcherPkgs: Set<String>,
        val defaultHomePkg: String?,
        val defaultDialerPkg: String?,
        val defaultSmsPkg: String?,
        val enabledImePkgs: Set<String>,
        val accessibilityPkgs: Set<String>,
        val activeAdminPkgs: Set<String>,
        val webViewPkg: String?,
        val managerPkgs: Set<String>
    )

    private val criticalExactPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.providers.contacts",
        "com.android.providers.userdictionary",
        "com.android.keychain",
        "com.android.externalstorage",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.bluetooth",
        "com.android.se",
        "com.android.shell",
        "com.android.certinstaller",
        "com.android.vpndialogs",
        "com.android.managedprovisioning",
        "com.android.captiveportallogin",
        "com.google.android.captiveportallogin",
        "com.android.carrierconfig",
        "com.android.carrierdefaultapp",
        "com.android.stk",
        "com.android.inputmethod.latin",
        "com.qualcomm.qti.telephonyservice",
        "com.samsung.android.incallui",
        "com.miui.securitycenter",
        "com.android.webview",
        "com.google.android.webview",
        "com.huawei.webview"
    )

    private val criticalPrefixes = listOf(
        "com.android.networkstack",
        "com.google.android.networkstack",
        "com.android.wifi",
        "com.google.android.wifi",
        "com.android.ims"
    )

    private val cautionRules: Map<String, String> = mapOf(
        "com.google.android.gms" to "Google Play Services — push notifications, Google sign-in, and location APIs rely on it.",
        "com.google.android.gsf" to "Google Services Framework — Play Services and account syncing stop working if frozen.",
        "com.android.vending" to "Google Play Store — app installs, updates, and license checks pause while frozen.",
        "com.google.android.googlequicksearchbox" to "Google app — Assistant, Gemini voice/search, and Lens features depend on it.",
        "com.google.android.ext.services" to "Android Services Library — notification ranking and autofill helpers.",
        "com.google.android.ext.shared" to "Android Shared Library — shared framework components for Google apps.",
        "com.google.android.as" to "Android System Intelligence — smart replies, live captions, and Smart Select.",
        "com.google.android.tts" to "Speech Services — text-to-speech and accessibility voice output pause while frozen.",
        "com.google.android.projection.gearhead" to "Android Auto — car projection stops until unfrozen.",
        "com.android.providers.calendar" to "Calendar Storage — third-party calendar apps and widgets cannot sync events.",
        "com.android.deskclock" to "Clock — scheduled alarms and timers will not fire while frozen.",
        "com.google.android.deskclock" to "Google Clock — scheduled alarms and timers will not fire while frozen.",
        "com.android.nfc" to "NFC Service — tap-to-pay and NFC tag reading stop while frozen.",
        "com.android.mtp" to "MTP Host — USB file transfer to a PC stops working while frozen.",
        "com.android.companiondevicemanager" to "Companion Device Manager — smartwatch and Bluetooth accessory pairing depends on it.",
        "com.android.contacts" to "Contacts — caller ID lookup and contact picking may degrade.",
        "com.google.android.contacts" to "Google Contacts — caller ID and contact picker integration pause while frozen.",
        "com.google.android.dialer" to "Phone app — incoming/outgoing call UI may fail if it is your dialer.",
        "com.google.android.apps.messaging" to "Messages — SMS/RCS delivery and notifications stop while frozen.",
        "com.xiaomi.finddevice" to "Xiaomi Find Device — freezing can trigger Mi Account lock loops on MIUI/HyperOS.",
        "com.xiaomi.account" to "Xiaomi Account — cloud sync and bootloader/account checks rely on it.",
        "com.xiaomi.joyose" to "Xiaomi Joyose — game/thermal tuning component; freezing may alter gaming behavior.",
        "com.miui.cloudservice" to "Xiaomi Cloud — cloud backup and Mi sync pause while frozen.",
        "com.samsung.android.samsungaccount" to "Samsung Account — Galaxy Store, SmartThings, and Samsung Cloud stop syncing.",
        "com.samsung.android.mobileservice" to "Samsung Experience Service — Samsung account & linked Galaxy features rely on it."
    )

    private val cautionPrefixes = listOf(
        "com.android.providers.media",
        "com.google.android.providers.media",
        "com.android.providers.downloads",
        "com.google.android.syncadapters"
    )

    private val safeKnownBloat: Map<String, String> = mapOf(
        "com.android.egg" to "Android Easter Egg — completely safe to freeze.",
        "com.android.bookmarkprovider" to "Bookmark Provider — legacy browser bookmarks storage; safe to freeze.",
        "com.android.printspooler" to "Print Spooler — only needed when printing directly from Android.",
        "com.android.bips" to "Default Print Service — only needed for wireless printer discovery.",
        "com.android.wallpaper.livepicker" to "Live Wallpaper Picker — safe to freeze if you use static wallpapers.",
        "com.google.android.printservice.recommendation" to "Print Service Recommendation — safe to freeze unless using mobile printing.",
        "com.google.android.feedback" to "Feedback agent — telemetry/bug report sender; safe to freeze.",
        "com.google.android.marvin.talkback" to "Android Accessibility Suite (TalkBack) — safe if you do not use TalkBack or Switch Access.",
        "com.google.android.apps.wellbeing" to "Digital Wellbeing — screen time tracker; safe to freeze.",
        "com.google.android.videos" to "Google TV — optional streaming app; safe to freeze.",
        "com.google.android.music" to "Legacy Google Play Music — safe to freeze.",
        "com.google.android.apps.tachyon" to "Google Meet — optional video calling app; safe to freeze.",
        "com.google.android.apps.magazines" to "Google News — optional news reader; safe to freeze.",
        "com.google.android.apps.books" to "Play Books — optional e-book reader; safe to freeze.",
        "com.google.android.apps.podcasts" to "Google Podcasts — optional media app; safe to freeze.",
        "com.google.android.apps.youtube.music" to "YouTube Music — optional media app; safe to freeze.",
        "com.google.android.youtube" to "YouTube — safe to freeze when not in use.",
        "com.google.android.apps.docs" to "Google Drive — safe to freeze; unfreezes cleanly when needed.",
        "com.google.android.apps.photos" to "Google Photos — photo backup pauses while frozen; safe if using another gallery.",
        "com.google.android.gm" to "Gmail — email push notifications pause while frozen.",
        "com.google.android.apps.maps" to "Google Maps — safe to freeze between trips.",
        "com.google.android.keep" to "Google Keep — safe to freeze; sync resumes on unfreeze.",
        "com.android.chrome" to "Chrome — safe to freeze if you use another browser.",
        "com.facebook.system" to "Meta App Installer — preinstalled Facebook background helper; safe to freeze.",
        "com.facebook.appmanager" to "Meta App Manager — preinstalled Facebook updater helper; safe to freeze.",
        "com.facebook.services" to "Meta Services — preinstalled Facebook background service; safe to freeze.",
        "com.microsoft.appmanager" to "Microsoft App Manager — preinstalled Microsoft helper; safe to freeze.",
        "com.amazon.appmanager" to "Amazon App Manager — preinstalled Amazon helper; safe to freeze.",
        "com.netflix.partner.activation" to "Netflix Partner Activation — preinstalled promo stub; safe to freeze.",
        "com.miui.analytics" to "MIUI Analytics — Xiaomi telemetry collector; safe to freeze.",
        "com.miui.msa.global" to "MIUI System Ads (msa) — MIUI ad component; safe to freeze.",
        "com.miui.daemon" to "MIUI Daemon — Xiaomi background logging service; safe to freeze.",
        "com.miui.bugreport" to "Xiaomi Bug Report — diagnostic log uploader; safe to freeze.",
        "com.miui.yellowpage" to "Yellow Pages — Xiaomi caller directory/promotion service; safe to freeze.",
        "com.miui.player" to "Mi Music — optional OEM music player; safe to freeze.",
        "com.miui.videoplayer" to "Mi Video — optional OEM video player; safe to freeze.",
        "com.xiaomi.mipicks" to "GetApps — Xiaomi alternative app store; safe to freeze.",
        "com.xiaomi.glgm" to "Xiaomi Games — optional OEM game hub; safe to freeze.",
        "com.samsung.android.app.tips" to "Samsung Tips — tutorial guide app; safe to freeze.",
        "com.samsung.android.ardrawing" to "AR Doodle — optional camera AR effect; safe to freeze.",
        "com.samsung.android.aremoji" to "AR Emoji — optional avatar app; safe to freeze.",
        "com.samsung.android.kidsinstaller" to "Samsung Kids Installer — optional kids mode installer; safe to freeze.",
        "com.samsung.android.game.gamehome" to "Samsung Gaming Hub — optional game launcher; safe to freeze.",
        "com.samsung.android.game.gametools" to "Game Booster / Tools — optional gaming overlay; safe to freeze.",
        "com.samsung.android.visionintelligence" to "Bixby Vision — optional camera visual search; safe to freeze.",
        "com.samsung.android.app.spage" to "Samsung Free / Daily — optional feed screen; safe to freeze.",
        "com.samsung.android.scloud" to "Samsung Cloud — optional cloud backup; safe to freeze."
    )

    private val safeKnownPrefixes = listOf(
        "com.android.dreams.",
        "com.samsung.android.bixby",
        "com.samsung.android.spay"
    )

    private val cautionUserKeywords = listOf(
        "whatsapp", "telegram", "signal", "viber", "discord", "slack", "teams",
        "authenticator", "authy", "bitwarden", "keepass", "1password", "lastpass",
        "wireguard", "openvpn", "tailscale", "mullvad", "protonvpn", "adguard",
        "clock", "alarm", "launcher", "keyboard", "ime"
    )

    suspend fun scanAll(context: Context): List<ScanEntry> = withContext(Dispatchers.Default) {
        val pm = context.packageManager
        val env = buildEnvironment(context, pm)
        val checkedSet = HailData.checkedList.mapTo(mutableSetOf()) { it.packageName }
        val installed = HPackages.getInstalledApplications()
        val collator = Collator.getInstance()

        installed.map { info ->
            val pkg = info.packageName
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val activeAction = AppManager.activeFreezeAction(pkg, info)
            val (safety, reason) = classify(pkg, info, isSystem, env)
            ScanEntry(
                packageName = pkg,
                label = label,
                appInfo = info,
                isSystem = isSystem,
                safety = safety,
                reason = reason,
                activeFreezeAction = activeAction,
                inHail = pkg in checkedSet
            )
        }.sortedWith { a, b ->
            val safetyCmp = a.safety.ordinal.compareTo(b.safety.ordinal)
            if (safetyCmp != 0) safetyCmp else collator.compare(a.label, b.label)
        }
    }

    /** Builds a Google search URL querying safety, functionality, and impact of freezing an app. */
    fun buildGoogleSafetySearchUrl(label: String, packageName: String): String {
        val query = "\"$packageName\" \"$label\" android safe to freeze disable what does it do what stops working description"
        return Uri.Builder()
            .scheme("https")
            .authority("www.google.com")
            .path("search")
            .appendQueryParameter("q", query)
            .build()
            .toString()
    }

    @SuppressLint("InlinedApi")
    @Suppress("DEPRECATION")
    private fun buildEnvironment(context: Context, pm: PackageManager): ScanEnvironment {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launcherFlags = if (HTarget.N) {
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            PackageManager.GET_DISABLED_COMPONENTS or PackageManager.GET_UNINSTALLED_PACKAGES
        }
        val launcherPkgs = runCatching {
            if (HTarget.T) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(launcherFlags.toLong()))
            } else {
                pm.queryIntentActivities(launcherIntent, launcherFlags)
            }
        }.getOrDefault(emptyList()).mapNotNullTo(mutableSetOf()) { it.activityInfo?.packageName }

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultHomePkg = runCatching {
            if (HTarget.T) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()?.activityInfo?.packageName

        val defaultDialerPkg = runCatching {
            context.getSystemService<TelecomManager>()?.defaultDialerPackage
        }.getOrNull()

        val defaultSmsPkg = runCatching {
            Telephony.Sms.getDefaultSmsPackage(context)
        }.getOrNull()

        val enabledImePkgs = runCatching {
            context.getSystemService<InputMethodManager>()?.enabledInputMethodList?.mapTo(mutableSetOf()) {
                it.packageName
            }
        }.getOrNull() ?: emptySet()

        val accessibilityPkgs = runCatching {
            context.getSystemService<AccessibilityManager>()
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.mapNotNullTo(mutableSetOf()) { it.resolveInfo?.serviceInfo?.packageName }
        }.getOrNull() ?: emptySet()

        val activeAdminPkgs = runCatching {
            context.getSystemService<DevicePolicyManager>()?.activeAdmins?.mapTo(mutableSetOf()) {
                it.packageName
            }
        }.getOrNull() ?: emptySet()

        val webViewPkg = if (HTarget.O) {
            runCatching { WebView.getCurrentWebViewPackage()?.packageName }.getOrNull()
        } else null

        val dhizukuOwner = runCatching { Dhizuku.getOwnerPackageName() }.getOrNull()
        val managerPkgs = setOfNotNull(
            BuildConfig.APPLICATION_ID,
            dhizukuOwner,
            "moe.shizuku.privileged.api",
            "rikka.shizuku",
            "com.oasisfeng.island",
            "com.oasisfeng.island.fdroid",
            "me.weishu.kernelsu",
            "com.topjohnwu.magisk",
            "io.github.vvb2060.magisk",
            "org.lsposed.manager"
        )

        return ScanEnvironment(
            launcherPkgs = launcherPkgs,
            defaultHomePkg = defaultHomePkg,
            defaultDialerPkg = defaultDialerPkg,
            defaultSmsPkg = defaultSmsPkg,
            enabledImePkgs = enabledImePkgs,
            accessibilityPkgs = accessibilityPkgs,
            activeAdminPkgs = activeAdminPkgs,
            webViewPkg = webViewPkg,
            managerPkgs = managerPkgs
        )
    }

    private fun classify(
        pkg: String,
        info: ApplicationInfo,
        isSystem: Boolean,
        env: ScanEnvironment
    ): Pair<SafetyLevel, String> {
        if (pkg in env.managerPkgs) {
            return SafetyLevel.CRITICAL to "Privilege or freeze manager — Hail Next and active device owners/root helpers rely on it."
        }
        if (pkg in env.activeAdminPkgs) {
            return SafetyLevel.CRITICAL to "Active Device Admin / Owner — freezing can revoke admin control or break policy locks."
        }
        if (pkg == env.defaultHomePkg) {
            return SafetyLevel.CRITICAL to "Active Home launcher — freezing removes your Home screen."
        }
        if (pkg in env.enabledImePkgs) {
            return SafetyLevel.CRITICAL to "Active keyboard (IME) — freezing disables typing input until another keyboard is active."
        }
        if (pkg == env.webViewPkg) {
            return SafetyLevel.CRITICAL to "Active Android System WebView — most apps crash when displaying web content without it."
        }
        if (pkg == env.defaultDialerPkg) {
            return SafetyLevel.CRITICAL to "Default Phone app — required for placing and answering calls."
        }
        if (pkg == env.defaultSmsPkg) {
            return SafetyLevel.CRITICAL to "Default SMS app — required for receiving text messages and OTPs."
        }
        if (pkg in criticalExactPackages || criticalPrefixes.any { pkg.startsWith(it) }) {
            return SafetyLevel.CRITICAL to "Core Android system component — freezing risks bootloops, crashes, or UI lockouts."
        }

        val isPersistent = (info.flags and ApplicationInfo.FLAG_PERSISTENT) != 0
        val appUid = info.uid % 100_000
        if (isSystem && (appUid == Process.SYSTEM_UID || appUid == Process.PHONE_UID || isPersistent)) {
            if (pkg in safeKnownBloat || safeKnownPrefixes.any { pkg.startsWith(it) }) {
                return SafetyLevel.SAFE to (safeKnownBloat[pkg] ?: "Optional OEM feature — safe to freeze.")
            }
            return SafetyLevel.CRITICAL to "Runs as core system/phone UID or persistent OS process — freezing may cause instability or bootloop."
        }

        if (isSystem && (".overlay" in pkg || ".auto_generated_rro" in pkg || pkg.endsWith(".rro"))) {
            return SafetyLevel.CRITICAL to "System UI theme or hardware resource overlay (RRO) — do not freeze."
        }

        // Known safe preinstalled apps/telemetry take precedence over generic system heuristics.
        safeKnownBloat[pkg]?.let { return SafetyLevel.SAFE to it }
        if (safeKnownPrefixes.any { pkg.startsWith(it) }) {
            return SafetyLevel.SAFE to "Optional OEM service or preinstalled feature — generally safe to freeze if unused."
        }

        cautionRules[pkg]?.let { return SafetyLevel.CAUTION to it }
        if (cautionPrefixes.any { pkg.startsWith(it) }) {
            return SafetyLevel.CAUTION to "System media, downloads, or sync provider — file pickers or background sync will stop while frozen."
        }

        if (pkg in env.accessibilityPkgs) {
            return SafetyLevel.CAUTION to "Enabled Accessibility Service — automation, gestures, or assistive features stop while frozen."
        }

        if (isSystem) {
            val isPriv = HPackages.isPrivilegedApp(pkg)
            val hasLauncher = pkg in env.launcherPkgs
            return when {
                !hasLauncher -> SafetyLevel.CAUTION to "Background system service with no launcher icon — check with Google before freezing in case system features depend on it."
                isPriv -> SafetyLevel.CAUTION to "Privileged system app — usable to freeze if unwanted, though camera/system integrations may rely on it."
                else -> SafetyLevel.SAFE to "Preinstalled user-facing app — safe to freeze when not used; OS core remains unaffected."
            }
        }

        val lowerPkg = pkg.lowercase()
        if (cautionUserKeywords.any { it in lowerPkg }) {
            return SafetyLevel.CAUTION to "Messaging, authenticator, alarm, launcher, or VPN app — incoming alerts, codes, or tunnels pause while frozen."
        }
        if (HTarget.O && info.category == ApplicationInfo.CATEGORY_PRODUCTIVITY) {
            return SafetyLevel.SAFE to "User productivity/utility app — safe to freeze on demand; background sync pauses until opened."
        }
        return SafetyLevel.SAFE to "User-installed app — safe to freeze when idle; notifications and background work pause until unfrozen."
    }
}
