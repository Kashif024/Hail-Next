package com.hailnext.app.utils

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import androidx.annotation.RequiresApi
import androidx.core.content.getSystemService
import com.hailnext.app.BuildConfig
import com.hailnext.app.HailApp.Companion.app
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuBinderWrapper
import org.lsposed.hiddenapibypass.HiddenApiBypass

object HDhizuku {
    enum class OwnerType { NONE, DEVICE_OWNER, PROFILE_OWNER, ADMIN }

    data class DhizukuStatus(
        val bound: Boolean,
        val permissionGranted: Boolean,
        val ownerPackage: String?,
        val ownerComponent: ComponentName?,
        val ownerType: OwnerType,
        val delegationGranted: Boolean
    )

    private data class OwnerDpm(val owner: ComponentName, val dpm: DevicePolicyManager)

    private val dpm = app.getSystemService<DevicePolicyManager>()!!

    @Volatile
    private var cachedOwnerDpm: OwnerDpm? = null

    @Volatile
    private var canUseDelegation = true

    /** Returns live diagnostic state for Dhizuku binding, permission, owner role, and delegation. */
    fun getStatus(): DhizukuStatus {
        val bound = runCatching { Dhizuku.init(app) }.getOrDefault(false)
        if (!bound) return DhizukuStatus(false, false, null, null, OwnerType.NONE, false)
        val granted = runCatching { Dhizuku.isPermissionGranted() }.getOrDefault(false)
        val ownerComponent = runCatching { Dhizuku.getOwnerComponent() }.getOrNull()
        val ownerPackage = ownerComponent?.packageName ?: runCatching { Dhizuku.getOwnerPackageName() }.getOrNull()
        val ownerType = when {
            ownerPackage != null && dpm.isDeviceOwnerApp(ownerPackage) -> OwnerType.DEVICE_OWNER
            ownerPackage != null && dpm.isProfileOwnerApp(ownerPackage) -> OwnerType.PROFILE_OWNER
            ownerComponent != null && dpm.isAdminActive(ownerComponent) -> OwnerType.ADMIN
            else -> OwnerType.NONE
        }
        val delegation = granted && HTarget.O && runCatching {
            Dhizuku.getDelegatedScopes().contains(DevicePolicyManager.DELEGATION_PACKAGE_ACCESS)
        }.getOrDefault(false)
        return DhizukuStatus(bound, granted, ownerPackage, ownerComponent, ownerType, delegation)
    }

    /** Initializes Dhizuku and requests package-access delegation when available. */
    fun init() {
        canUseDelegation = true
        if (ensureAuthorized() && HTarget.O) {
            canUseDelegation = ensureDelegated()
        }
    }

    /** Ensures Dhizuku IPC is bound and permission is granted before making policy calls. */
    private fun ensureAuthorized(): Boolean = runCatching {
        Dhizuku.init(app) && Dhizuku.isPermissionGranted()
    }.onFailure { HLog.e(it) }.getOrDefault(false)

    fun isReady(): Boolean = ensureAuthorized()

    @RequiresApi(Build.VERSION_CODES.O)
    fun setDelegatedScopes() {
        val scope = DevicePolicyManager.DELEGATION_PACKAGE_ACCESS
        if (!Dhizuku.getDelegatedScopes().contains(scope))
            Dhizuku.setDelegatedScopes(arrayOf(scope))
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun ensureDelegated(): Boolean = runCatching {
        val scope = DevicePolicyManager.DELEGATION_PACKAGE_ACCESS
        if (Dhizuku.getDelegatedScopes().contains(scope)) return true
        Dhizuku.setDelegatedScopes(arrayOf(scope))
        Dhizuku.getDelegatedScopes().contains(scope)
    }.onFailure { HLog.e(it) }.getOrDefault(false)

    /**
     * Wraps the binder-backed field [fieldName] on [target] with [Dhizuku.binderWrapper] once
     * so IPC calls execute with Dhizuku's UID.
     */
    @SuppressLint("PrivateApi")
    private fun wrapBinderField(target: Any, fieldName: String, stubClassName: String) {
        if (HTarget.P) HiddenApiBypass.setHiddenApiExemptions("")
        val field = target::class.java.getDeclaredField(fieldName).apply { isAccessible = true }
        val origin = field.get(target) ?: return
        val originBinder = (origin as IInterface).asBinder()
        if (originBinder is DhizukuBinderWrapper) return
        val proxy = Class.forName(stubClassName)
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, Dhizuku.binderWrapper(originBinder))
        field.set(target, proxy)
    }

    /**
     * Returns a [DevicePolicyManager] backed by [Dhizuku.binderWrapper] using the active
     * Device Owner or Profile Owner context so policy calls work without delegated scopes.
     */
    private fun getOwnerDpm(): OwnerDpm {
        val owner = Dhizuku.getOwnerComponent()
        cachedOwnerDpm?.takeIf { it.owner == owner }?.let { return it }
        synchronized(this) {
            cachedOwnerDpm?.takeIf { it.owner == owner }?.let { return it }
            val ownerContext =
                app.createPackageContext(owner.packageName, Context.CONTEXT_IGNORE_SECURITY)
            val ownerDpm = ownerContext.getSystemService<DevicePolicyManager>()!!
            wrapBinderField(ownerDpm, "mService", "android.app.admin.IDevicePolicyManager\$Stub")
            return OwnerDpm(owner, ownerDpm).also { cachedOwnerDpm = it }
        }
    }

    /**
     * Runs [delegated] with `DELEGATION_PACKAGE_ACCESS` on Android O+ when available, falling back
     * to [wrapped] with [Dhizuku.binderWrapper] so both Device Owner and Profile Owner work.
     */
    private inline fun runPolicyAction(
        delegated: () -> Boolean,
        wrapped: (OwnerDpm) -> Boolean
    ): Boolean {
        if (!ensureAuthorized()) return false
        if (HTarget.O && canUseDelegation) {
            if (ensureDelegated()) {
                val delegatedResult = runCatching(delegated).onFailure {
                    canUseDelegation = false
                    HLog.e(it)
                }.getOrDefault(false)
                if (delegatedResult) return true
            } else {
                canUseDelegation = false
            }
        }
        return runCatching { wrapped(getOwnerDpm()) }.onFailure { HLog.e(it) }.getOrDefault(false)
    }

    val lockScreen: Boolean
        get() = (ensureAuthorized() && runCatching {
            getOwnerDpm().dpm.lockNow()
            true
        }.onFailure { HLog.e(it) }.getOrDefault(false)) || runCatching {
            dpm.lockNow()
            true
        }.getOrDefault(false)

    fun setAppHidden(packageName: String, hidden: Boolean): Boolean = runPolicyAction(
        delegated = {
            dpm::class.java.getMethod(
                "setApplicationHidden",
                ComponentName::class.java,
                String::class.java,
                Boolean::class.java
            ).invoke(dpm, null, packageName, hidden) as Boolean
        },
        wrapped = { (owner, ownerDpm) ->
            ownerDpm.setApplicationHidden(owner, packageName, hidden)
        }
    )

    fun setAppSuspended(packageName: String, suspended: Boolean): Boolean = runPolicyAction(
        delegated = {
            (dpm::class.java.getMethod(
                "setPackagesSuspended",
                ComponentName::class.java,
                Array<String>::class.java,
                Boolean::class.java
            ).invoke(dpm, null, arrayOf(packageName), suspended) as Array<*>).isEmpty()
        },
        wrapped = { (owner, ownerDpm) ->
            HTarget.N && ownerDpm.setPackagesSuspended(owner, arrayOf(packageName), suspended).isEmpty()
        }
    )

    @SuppressLint("PrivateApi")
    private fun forceStopViaBinder(packageName: String): Boolean {
        if (!ensureAuthorized()) return false
        return runCatching {
            if (HTarget.P) HiddenApiBypass.setHiddenApiExemptions("")
            val serviceManager = Class.forName("android.os.ServiceManager")
            val binder = serviceManager.getMethod("getService", String::class.java)
                .invoke(null, Context.ACTIVITY_SERVICE) as? IBinder ?: return false
            val stub = Class.forName("android.app.IActivityManager\$Stub")
            val am = if (HTarget.P) {
                HiddenApiBypass.invoke(stub, null, "asInterface", Dhizuku.binderWrapper(binder))
            } else {
                stub.getMethod("asInterface", IBinder::class.java).invoke(null, Dhizuku.binderWrapper(binder))
            }
            if (HTarget.P) {
                HiddenApiBypass.invoke(am::class.java, am, "forceStopPackage", packageName, HPackages.myUserId)
            } else {
                am::class.java.getMethod("forceStopPackage", String::class.java, Int::class.java)
                    .invoke(am, packageName, HPackages.myUserId)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Kills [packageName] via privileged Dhizuku force-stop if permitted, or triggers a system
     * process kill using an immediate suspend/unsuspend pulse while preserving already-frozen apps.
     */
    fun killApp(packageName: String): Boolean {
        if (!ensureAuthorized()) return false
        val ownerPkg = runCatching { Dhizuku.getOwnerPackageName() }.getOrNull()
        if (packageName == BuildConfig.APPLICATION_ID || packageName == ownerPkg) return false
        if (HPackages.getApplicationInfoOrNull(packageName) == null) return false
        if (forceStopViaBinder(packageName)) {
            runCatching { app.getSystemService<ActivityManager>()?.killBackgroundProcesses(packageName) }
            return true
        }
        val alreadyFrozen = HPackages.isAppSuspended(packageName) ||
            HPackages.isAppHidden(packageName) ||
            HPackages.isAppDisabled(packageName)
        if (alreadyFrozen) {
            runCatching { app.getSystemService<ActivityManager>()?.killBackgroundProcesses(packageName) }
            return true
        }
        val killedByPulse = if (HTarget.N && setAppSuspended(packageName, true)) {
            setAppSuspended(packageName, false)
            true
        } else {
            false
        }
        runCatching { app.getSystemService<ActivityManager>()?.killBackgroundProcesses(packageName) }
        return killedByPulse
    }

    @SuppressLint("PrivateApi")
    fun uninstallApp(packageName: String): Boolean = runCatching {
        if (!ensureAuthorized()) return false
        val ownerPackage = Dhizuku.getOwnerPackageName()
        val installer = app.packageManager.packageInstaller
        if (HTarget.P) HiddenApiBypass.setHiddenApiExemptions("")
        val mPackageName = installer::class.java.getDeclaredField("mInstallerPackageName")
        mPackageName.isAccessible = true
        if (mPackageName.get(installer) != ownerPackage) {
            mPackageName.set(installer, ownerPackage)
        }
        wrapBinderField(installer, "mInstaller", "android.content.pm.IPackageInstaller\$Stub")
        installer.uninstall(
            packageName,
            PendingIntent.getActivity(
                app,
                0,
                Intent(),
                PendingIntent.FLAG_IMMUTABLE
            ).intentSender
        )
        true
    }.onFailure { HLog.e(it) }.getOrDefault(false)
}