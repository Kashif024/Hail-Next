# Hail Next

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
![Platform: Android 6.0+](https://img.shields.io/badge/Android-6.0%2B%20(API%2023--36)-3DDC84)
![Version: 1.0.0](https://img.shields.io/badge/Version-1.0.0-6750A4)
![Package: com.hailnext.app](https://img.shields.io/badge/Package-com.hailnext.app-informational)

**Hail Next** is a free-as-in-freedom Android app-freezing manager built with Material 3 & Jetpack Compose—giving you launcher-style home folders, sub-shortcuts, an app freeze safety scanner, automatic supporting-app unfreezing, file-open unfreezing, and fine-grained freeze automation.

> [!NOTE]
> **Attribution & License Notice (GNU GPLv3 Section 5):**  
> **Hail Next** is a modified continuation/fork based on [Hail (`aistra0528/Hail`)](https://github.com/aistra0528/Hail), originally created by Aistra and Hail contributors.  
> Modified and expanded for Hail Next in **2026**, and released in full under the **GNU General Public License v3.0** ([LICENSE](LICENSE)).

---

## ✨ What's New in Hail Next

### 📁 Launcher-Style Folders, Shortcuts & Home Customization
- **Drag-and-Drop Home Folders:** Long-press (~300 ms) and drag an app or shortcut onto another item (or an existing folder) to group them with frosted 2×2 preview icons, rounded Material 3 folder popups, inline title rename, **Freeze folder** / **Unfreeze folder**, and **Move out of folder** (auto-dissolving single-item folders).
- **Flexible Folder Management:** Long-press a folder (or tap `⋮` inside its popup) to **Add apps** directly from anywhere in Hail Next using a searchable picker with tag filters—or enable multi-select, pick 2+ apps, and tap **Create folder**.
- **In-App & System Shortcuts:** Browse and add app launcher/dynamic shortcuts or system shortcut builders (`Add shortcuts`) directly into Hail Next tabs and folders; launching automatically unfreezes the target app when needed.
- **Custom Labels & Icons:** Edit any app or shortcut's display name and icon (`Edit`) using images from your gallery, icons from another installed app, or installed icon packs.
- **Improved Icon Packs & Borderless Home Shortcuts:** Proper `appfilter.xml` parsing (`res/xml`, `res/raw`, `assets`, `<calendar>`, exact launch component matching) plus adaptive/full-bleed framing when pinning icons to your home screen.
- **Nova & Launcher Folder Export:** Pin every app in a tag individually for launcher folders, or pin a single-icon **Stacked Tag Folder** popup overlay.
- **Minimalist Material 3 Visual Controls:**
  - Dot-free Home grid with Material 3 action bottom sheets (`AppActionSheet`).
  - Sliders for **Home icon size** (`36–72 dp`) and **Frozen app opacity**.
  - **Hide app labels** mode for icon-only grids, **OLED pure black** dark mode, and optional wallpaper **Dynamic colors**.
  - **Method-colored snowflake badges** visually distinguish Hide, Suspend, Disable, and Force Stop at a glance.
  - Full **Tag Manager**: rename tags, reorder tabs (`Move up` / `Move down`), mark tabs **Keep frozen** (with a shield indicator), and hide tags from Home tabs.
  - **Hold-to-Select-All:** Long-press the multi-select icon on Home to select or unselect every app in the active tab at once.

### 🛡️ Smarter Freezing, App Killing & Safety
- **App Safety Scanner:** Built-in **Scanner** tab analyzes installed **User and System** packages using active Android roles, system privileges, and heuristics—with **Frozen** / **Active**, **All / User / System**, and **Safe / Caution / Unsafe** filters, tap-to-freeze/add actions, and long-press Google safety research shortcuts.
- **Secondary App Kill Engine (`Kill app`, `Kill on launch`, `Kill on boot`):** Force-stop stubborn apps using **Shizuku** (plus optional Android 9+ `RUN_ANY_IN_BACKGROUND` restriction) or **Dhizuku** (`forceStopPackage`), trigger automatic kills whenever selected apps launch (from Hail Next or externally), and kill configured apps automatically after device boot.
- **Supporting Apps Auto-Unfreeze:** Link dependency apps (for example, unfreezing a companion service whenever the main app launches) so multi-app workflows work reliably from frozen state.
- **File Opener (*"Open with Hail Next"*):** Enable **File opener** in Settings so Hail Next appears in Android's *Open with* chooser, allowing frozen viewers/editors to unfreeze and open files directly—with optional remembered *"Always use"* per-extension/MIME rules.
- **Per-App & Per-Tag Freeze Methods & Protections:** Override freeze method per app or per tag (`Hide`, `Suspend`, `Disable`, `Force Stop`), mark **Keep frozen** per app or per tab to skip during **Unfreeze all**, or mark **Whitelist** to skip during batch freeze actions.
- **Dhizuku Owner Diagnostics & Launcher Unsuspend Support:**
  - Live **Dhizuku** diagnostics in Settings showing binding status, permission, package delegation, and active role (**Device Owner**, **Profile Owner**, or Admin).
  - Suspended *"Blocked by work policy"* **App Info** redirect sheet (`ACTION_SHOW_APP_INFO`) plus optional **Xposed / LSPosed** hook (`LaunchAppHook`) for automatic unfreezing on launcher tap.

### ⚡ Automation, Low-Overhead Background & Backup
- **Smarter, Lightweight Auto-Freeze Service:** Auto-freeze after lock or on app/screen exit with configurable delays, **Pause / Resume** quick controls, and guards to **Skip while charging**, **Skip foreground app**, **Skip notifying apps**, or **Skip playing media**.
- **Optimized Background Resource Usage:** Uses incremental `UsageEvents` cursoring, pauses polling while the screen is off, enables boot/uninstall receivers only when configured, and releases UI icon bitmaps and parsed icon-pack caches automatically when backgrounded.
- **Install & Uninstall Lifecycle Hooks:** Get alerted or auto-freeze newly installed apps, and optionally auto-remove uninstalled packages from Hail Next.
- **Configurable Home Screen Widget:** Resizable app widget showing All, Pinned, or a specific Tag, with optional quick action bar and adjustable background opacity.
- **Full v2 JSON Backup & Restore + Biometric Lock:** Export and restore checked apps, tags (including order, Keep-frozen & hidden flags), kill-on-launch / kill-on-boot rules, folders, shortcuts, custom labels/icons, settings, and file-opener rules—plus optional biometric app lock.

---

## ❄️ Freeze Methods

- **Disable:** Disables apps cleanly without losing user data (hidden from launcher & marked Disabled in system Settings; unfreeze re-enables them).
- **Hide:** Hides packages from launcher and Settings UI while keeping app data intact (`unhide` restores them).
- **Suspend (Android 7.0+):** Keeps icons visible in grayscale, blocks interactions/notifications/audio, and unfreezes smoothly on demand—without hiding icons from launcher folders.
- **Force Stop:** Stops running background processes on supported privileged/Shizuku/Root modes.

---

## 🔧 Working Modes

> [!IMPORTANT]
> **Any app frozen by a method/mode should be unfrozen with a compatible mode.**  
> For most Android 11+ (wireless debugging) or rooted devices, **Shizuku** or **Dhizuku** offers the smoothest workflow.

| Privilege / Mode | Force Stop | Disable | Hide | Suspend |
|---|:---:|:---:|:---:|:---:|
| [Shizuku](https://github.com/RikkaApps/Shizuku) (Root) / [Sui](https://github.com/RikkaApps/Sui) | ✓ | ✓ | ✓ | ✓ |
| [Shizuku](https://github.com/RikkaApps/Shizuku) (ADB) | ✓ | ✓ | ✗ | ✓ |
| Root (`su`) | ✓ | ✓ | ✓ | ✓ |
| [Dhizuku](https://github.com/iamr0s/Dhizuku) (Device / Profile Owner)* | ✗ | ✗ | ✓ | ✓ |
| Device Owner / Owner Mode | ✗ | ✗ | ✓ | ✓ |
| [Island](https://github.com/oasisfeng/island) / [Insular](https://gitlab.com/secure-system/Insular) | ✗ | ✗ | ✓ | ✓ |
| Privileged System App | ✓ | ✓ | ✗ | ✗ |

*\* Note: Android Profile Owner capability depends on OEM/Android policy restrictions for package hide/suspend; live diagnostics appear under Settings → Working mode.*

<details>
<summary><strong>Device Owner ADB Setup, Privileged System App & Emergency Revert</strong></summary>

### Device Owner (ADB)
> **Remove Hail Next as Device Owner before uninstalling it (`Settings → Remove Device Owner`).**

```shell
adb shell dpm set-device-owner com.hailnext.app/com.hailnext.app.receiver.DeviceAdminReceiver
```

### Privileged System App (`privapp-permissions`)
```xml
<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="com.hailnext.app">
        <permission name="android.permission.PACKAGE_USAGE_STATS"/>
        <permission name="android.permission.FORCE_STOP_PACKAGES"/>
        <permission name="android.permission.CHANGE_COMPONENT_ENABLED_STATE"/>
        <permission name="android.permission.MANAGE_APP_OPS_MODES"/>
    </privapp-permissions>
</permissions>
```

### Emergency Unfreeze via ADB
Replace `com.package.name` with the target app package:
```shell
# Enable app
adb shell pm enable com.package.name
# Unhide app (root required)
adb shell su -c pm unhide com.package.name
# Unsuspend app
adb shell pm unsuspend com.package.name
```

</details>

---

## 🤖 Automation API & Deep Links

Use `adb shell am start -a <action> ...` or automation tools (Tasker, MacroDroid, shortcuts):

### Intent Actions (`com.hailnext.app.action.*`)
- `com.hailnext.app.action.LAUNCH` — Unfreeze and launch (`-e package com.package.name`, optional `-e tag "Tag name"`)
- `com.hailnext.app.action.FREEZE` — Freeze app (`-e package com.package.name`)
- `com.hailnext.app.action.UNFREEZE` — Unfreeze app (`-e package com.package.name`)
- `com.hailnext.app.action.ADD_AND_FREEZE` — Add package to Hail Next and freeze (`-e package com.package.name`)
- `com.hailnext.app.action.FREEZE_TAG` — Freeze non-whitelisted apps in tag (`-e tag "Tag name"`)
- `com.hailnext.app.action.UNFREEZE_TAG` — Unfreeze non-keep-frozen apps in tag (`-e tag "Tag name"`)
- `com.hailnext.app.action.OPEN_TAG_FOLDER` — Open floating Tag Folder overlay (`-e tag "Tag name"` or `--ei tag_id <id>`)
- `com.hailnext.app.action.LAUNCH_SHORTCUT` — Launch saved Hail Next shortcut (`-e shortcut_id <id>`)
- `com.hailnext.app.action.FREEZE_ALL` / `UNFREEZE_ALL` / `FREEZE_NON_WHITELISTED` / `FREEZE_AUTO`
- `com.hailnext.app.action.LOCK` / `LOCK_FREEZE`
- `com.hailnext.app.action.PAUSE_AUTO_FREEZE` / `RESUME_AUTO_FREEZE`

### URI Schemes (`hailnext://` and `hail://`)
Both `hailnext://...` and `hail://...` are supported:
- `hailnext://launch?package=xxx`
- `hailnext://freeze?package=xxx`
- `hailnext://unfreeze?package=xxx`
- `hailnext://freeze_tag?tag=xxx`
- `hailnext://unfreeze_tag?tag=xxx`
- `hailnext://freeze_all` / `hailnext://unfreeze_all` / `hailnext://freeze_non_whitelisted` / `hailnext://freeze_auto`
- `hailnext://lock` / `hailnext://lock_freeze`

---

## 🛠️ Building from Source

1. Copy [signing.properties.sample](signing.properties.sample) to `signing.properties` and point it to your release keystore (both `signing.properties` and `*.jks` are ignored by [.gitignore](.gitignore)).
2. Build with Gradle (JDK 21, Android SDK 36):
   ```shell
   ./gradlew assembleRelease
   ```
   Output APK is generated at `app/build/outputs/apk/release/Hail-Next-v1.0.0.apk`.

---

## 📜 License & Credits

Hail Next is built upon the upstream **Hail** project by **Aistra** and its contributors:

```text
Hail Next (modified fork of Hail - Freeze Android apps)
Original Work:
    Copyright (C) 2021-2026 Aistra
    Copyright (C) 2022-2026 Hail contributors
Hail Next Modifications:
    Copyright (C) 2026 Hail Next contributors

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```
