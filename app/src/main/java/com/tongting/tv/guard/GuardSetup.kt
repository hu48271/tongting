package com.tongting.tv.guard

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.tongting.tv.MainActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates FFALCON/TCL sleep/wake takeover, standby step-out (disableSelf on SCREEN_OFF,
 * auto re-enable on SCREEN_ON so TCL's TclPowerManagerService never intercepts IR power-on),
 * accessibility self-healing after APK upgrades, and parent temporary escape overrides.
 */
object GuardSetup {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val screenWatcherRegistered = AtomicBoolean(false)

    @Volatile
    var isGuardServiceRunning: Boolean = false

    @Volatile
    var isNotificationListenerBound: Boolean = false

    @Volatile
    var isHomeActivityInFront: Boolean = false

    @Volatile
    var isGuardEnabledCached: Boolean = true

    @Volatile
    private var allowStockLauncherUntilElapsed: Long = 0L

    @Volatile
    private var temporarilyAllowedAppPkg: String? = null

    @Volatile
    private var lastBringFrontAt: Long = 0L

    fun isScreenInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive ?: true
    }

    fun allowStockLauncherTemporarily(durationMs: Long = 2 * 60 * 60 * 1000L) {
        allowStockLauncherUntilElapsed = SystemClock.elapsedRealtime() + durationMs
    }

    fun isStockLauncherTemporarilyAllowed(): Boolean {
        return SystemClock.elapsedRealtime() < allowStockLauncherUntilElapsed
    }

    fun clearStockLauncherOverride() {
        allowStockLauncherUntilElapsed = 0L
    }

    fun allowAppTemporarily(packageName: String) {
        temporarilyAllowedAppPkg = packageName
    }

    fun getTemporarilyAllowedApp(): String? = temporarilyAllowedAppPkg

    fun clearTemporaryOverrides() {
        allowStockLauncherUntilElapsed = 0L
        temporarilyAllowedAppPkg = null
    }

    fun hasWriteSecureSettings(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilityEnabledInSettings(context: Context): Boolean {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull()
        return AccessibilityListHelper.containsService(
            raw = raw,
            packageName = context.packageName,
            className = TongTingHomeGuardService::class.java.name
        )
    }

    /**
     * Registers a single lightweight process-level SCREEN_ON/SCREEN_OFF receiver so that
     * after TongTingHomeGuardService steps out via disableSelf() for clean TCL STR standby,
     * waking the TV automatically re-enables the guard and brings TongTingTV back to front.
     */
    fun ensureScreenStateWatcher(context: Context) {
        if (!screenWatcherRegistered.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        clearTemporaryOverrides()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        if (!isGuardEnabledCached) return
                        ensureAccessibilityEnabled(appCtx)
                        mainHandler.postDelayed({
                            if (isGuardEnabledCached && !isHomeActivityInFront && !isStockLauncherTemporarilyAllowed()) {
                                bringTongTingToFront(appCtx, force = true)
                            }
                        }, 500L)
                        mainHandler.postDelayed({
                            if (isGuardEnabledCached && !isGuardServiceRunning) {
                                rebindIfStalled(appCtx)
                            }
                        }, 2000L)
                    }
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appCtx.registerReceiver(receiver, filter)
            }
        }.onFailure {
            screenWatcherRegistered.set(false)
        }
    }

    /**
     * Cleanly unbinds TongTingHomeGuardService when the TV enters standby (ACTION_SCREEN_OFF)
     * so TCL's TclPowerManagerService never intercepts remote IR power-on (wakeup_pkg:system_server).
     * Strictly preserves TCL's built-in com.tcl.walleve services.
     */
    fun stepOutForStandby(service: AccessibilityService) {
        val appCtx = service.applicationContext
        ensureScreenStateWatcher(appCtx)
        isGuardServiceRunning = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (runCatching { service.disableSelf() }.isSuccess) {
                return
            }
        }
        if (!hasWriteSecureSettings(appCtx)) return
        runCatching {
            val resolver = appCtx.contentResolver
            val existing = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val stripped = AccessibilityListHelper.removeService(
                raw = existing,
                packageName = appCtx.packageName,
                className = TongTingHomeGuardService::class.java.name
            )
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, stripped)
        }
    }

    /**
     * Safely enables TongTingHomeGuardService while strictly preserving existing OEM services
     * (e.g., TCL's com.tcl.walleve voice assistant).
     * Never re-enables while the screen is OFF (standby).
     */
    fun ensureAccessibilityEnabled(context: Context): Boolean {
        ensureScreenStateWatcher(context)
        if (!isScreenInteractive(context)) return false
        if (!hasWriteSecureSettings(context)) return false
        return runCatching {
            val resolver = context.contentResolver
            val existing = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val updated = AccessibilityListHelper.appendService(
                raw = existing,
                packageName = context.packageName,
                className = TongTingHomeGuardService::class.java.name
            )
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        }.getOrDefault(false)
    }

    /**
     * On Android 11 (TCL tcl_mt5879_cn), upgrading an APK can leave its accessibility service
     * marked enabled in Settings.Secure but unbound. Removing and re-adding after 1.5s forces rebind.
     * Never runs while the screen is OFF (standby).
     */
    fun rebindIfStalled(context: Context) {
        ensureScreenStateWatcher(context)
        if (!isScreenInteractive(context)) return
        if (isGuardServiceRunning || !hasWriteSecureSettings(context)) return
        val appCtx = context.applicationContext
        runCatching {
            val resolver = appCtx.contentResolver
            val existing = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val stripped = AccessibilityListHelper.removeService(
                raw = existing,
                packageName = appCtx.packageName,
                className = TongTingHomeGuardService::class.java.name
            )
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, stripped)
        }
        mainHandler.postDelayed({
            if (!isGuardServiceRunning && isScreenInteractive(appCtx)) {
                ensureAccessibilityEnabled(appCtx)
            }
        }, 1500L)
    }

    fun bringTongTingToFront(context: Context, force: Boolean = false) {
        if (!isScreenInteractive(context)) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastBringFrontAt < 450L) return
        lastBringFrontAt = now
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        runCatching { context.startActivity(intent) }
    }
}
