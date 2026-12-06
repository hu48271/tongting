package com.tongting.tv.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.tongting.tv.TongTingApp
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.domain.apps.AppSchedulePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Lightweight FFALCON/TCL TV Home & App-Window Guard (AccessibilityService).
 * - Never reads screen content (canRetrieveWindowContent=false) and never filters key events
 *   (canRequestFilterKeyEvents=false) so TCL's IR power-on wakeup is never intercepted.
 * - Automatically steps out via disableSelf() on ACTION_SCREEN_OFF so the TV enters STR standby
 *   instantly and wakes cleanly on the first remote power press; GuardSetup's SCREEN_ON watcher
 *   re-enables this service upon wake.
 */
class TongTingHomeGuardService : AccessibilityService() {

    companion object {
        private val STOCK_LAUNCHER_PACKAGES = setOf(
            "com.tcl.cyberui",
            "com.tcl.tvlauncher",
            "com.tcl.launcher",
            "com.ffalcon.launcher",
            "com.google.android.tvlauncher",
            "com.android.tv.launcher"
        )

        // System overlays / settings / installers / IMEs that must never be blocked
        private val SYSTEM_EXEMPT_PREFIXES = listOf(
            "com.android.systemui",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.android.settings",
            "com.tcl.settings",
            "com.tcl.tvstatusbar",
            "com.tcl.insrc",
            "com.tcl.MultiScreenInteraction_TV",
            "com.tcl.walleve",
            "com.tcl.guard",
            "com.tcl.ui_mediaCenter",
            "com.tv.filemanager",
            "com.sohu.inputmethod",
            "com.baidu.input",
            "com.iflytek.inputmethod",
            "com.google.android.inputmethod",
            "android"
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var latestSettings: ParentalSettings = ParentalSettings()

    @Volatile
    private var currentForegroundPkg: String = ""

    private var lastToastAt = 0L

    private val periodicAppCheck = object : Runnable {
        override fun run() {
            if (!GuardSetup.isScreenInteractive(this@TongTingHomeGuardService)) {
                GuardSetup.stepOutForStandby(this@TongTingHomeGuardService)
                return
            }
            checkCurrentForegroundCompliance()
            handler.postDelayed(this, 15_000L)
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                // Immediately stop background timers, re-arm parental lock, and unbind cleanly for STR standby
                handler.removeCallbacksAndMessages(null)
                GuardSetup.clearTemporaryOverrides()
                GuardSetup.stepOutForStandby(this@TongTingHomeGuardService)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        GuardSetup.ensureScreenStateWatcher(applicationContext)

        // If Android bound us while the screen is already off, step out immediately for clean standby
        if (!GuardSetup.isScreenInteractive(this)) {
            GuardSetup.stepOutForStandby(this)
            return
        }

        GuardSetup.isGuardServiceRunning = true

        val app = application as? TongTingApp
        if (app != null) {
            scope.launch {
                app.parentalPrefs.settingsFlow.collectLatest { settings ->
                    latestSettings = settings
                    GuardSetup.isGuardEnabledCached = settings.guardEnabled
                }
            }
        }

        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(screenOffReceiver, filter)
            }
        }

        handler.removeCallbacks(periodicAppCheck)
        handler.postDelayed(periodicAppCheck, 15_000L)

        // If bound right after boot or wake while stock launcher is in front, take over cleanly
        if (latestSettings.guardEnabled && !GuardSetup.isHomeActivityInFront && !GuardSetup.isStockLauncherTemporarilyAllowed()) {
            handler.postDelayed({ enforceOnWake() }, 450L)
        }
    }

    private fun enforceOnWake() {
        if (!latestSettings.guardEnabled || !GuardSetup.isScreenInteractive(this)) return
        if (GuardSetup.isHomeActivityInFront || GuardSetup.isStockLauncherTemporarilyAllowed()) return
        val pkg = currentForegroundPkg
        if (pkg.isBlank() || pkg in STOCK_LAUNCHER_PACKAGES) {
            GuardSetup.bringTongTingToFront(this, force = true)
        } else {
            checkCurrentForegroundCompliance()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!GuardSetup.isScreenInteractive(this)) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank()) return
        currentForegroundPkg = pkg

        if (pkg == packageName) {
            GuardSetup.clearStockLauncherOverride()
            return
        }

        val settings = latestSettings
        if (!settings.guardEnabled) return

        // 1. Stock launcher appeared (wake from sleep, Home button, or app exit)
        if (pkg in STOCK_LAUNCHER_PACKAGES) {
            if (!GuardSetup.isStockLauncherTemporarilyAllowed()) {
                GuardSetup.bringTongTingToFront(this)
            }
            return
        }

        // 2. Third-party app compliance check against parent time windows
        if (!isSystemExempt(pkg)) {
            val allowed = AppSchedulePolicy.canLaunchApp(
                packageName = pkg,
                windows = settings.appTimeWindows,
                alwaysBlockedPackages = settings.alwaysBlockedAppPackages,
                temporarilyAllowedPackage = GuardSetup.getTemporarilyAllowedApp()
            )
            if (!allowed) {
                GuardSetup.bringTongTingToFront(this)
                showRateLimitedToast("当前未到 App 开放时间，仅可观看启蒙视频")
            }
        }
    }

    private fun checkCurrentForegroundCompliance() {
        val settings = latestSettings
        if (!settings.guardEnabled || GuardSetup.isHomeActivityInFront || !GuardSetup.isScreenInteractive(this)) return
        val pkg = currentForegroundPkg
        if (pkg.isBlank() || pkg == packageName || isSystemExempt(pkg)) return

        if (pkg in STOCK_LAUNCHER_PACKAGES) {
            if (!GuardSetup.isStockLauncherTemporarilyAllowed()) {
                GuardSetup.bringTongTingToFront(this)
            }
            return
        }

        val allowed = AppSchedulePolicy.canLaunchApp(
            packageName = pkg,
            windows = settings.appTimeWindows,
            alwaysBlockedPackages = settings.alwaysBlockedAppPackages,
            temporarilyAllowedPackage = GuardSetup.getTemporarilyAllowedApp()
        )
        if (!allowed) {
            GuardSetup.bringTongTingToFront(this, force = true)
            showRateLimitedToast("App 开放时间已结束，已返回童听启蒙")
        }
    }

    private fun isSystemExempt(pkg: String): Boolean {
        return SYSTEM_EXEMPT_PREFIXES.any { prefix -> pkg == prefix || pkg.startsWith("$prefix.") }
    }

    private fun showRateLimitedToast(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastToastAt < 3500L) return
        lastToastAt = now
        handler.post {
            Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        GuardSetup.isGuardServiceRunning = false
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenOffReceiver) }
        scope.cancel()
    }
}
