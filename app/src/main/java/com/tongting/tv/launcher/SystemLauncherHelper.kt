package com.tongting.tv.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.tongting.tv.guard.GuardSetup

/**
 * Helper for FFALCON / TCL Android TV launcher & settings navigation.
 * Automatically grants temporary guard bypass when parents explicitly switch back to stock launcher.
 */
object SystemLauncherHelper {
    private val preferredSystemLaunchers = listOf(
        "com.tcl.cyberui",           // 雷鸟 / TCL 灵控桌面
        "com.tcl.tvlauncher",        // TCL 经典桌面
        "com.tcl.launcher",
        "com.ffalcon.launcher",
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.android.tv.launcher"
    )

    fun isDefaultHomeApp(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    fun findOriginalTvLauncher(context: Context): ComponentName? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val candidates = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != context.packageName }

        if (candidates.isEmpty()) return null

        for (pkg in preferredSystemLaunchers) {
            val match = candidates.firstOrNull { it.activityInfo.packageName == pkg }
            if (match != null) {
                return ComponentName(match.activityInfo.packageName, match.activityInfo.name)
            }
        }
        val first = candidates.first()
        return ComponentName(first.activityInfo.packageName, first.activityInfo.name)
    }

    fun openOriginalTvLauncher(context: Context): Boolean {
        val target = findOriginalTvLauncher(context) ?: return false
        GuardSetup.allowStockLauncherTemporarily()
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            component = target
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openSystemSettings(context: Context): Boolean {
        // On TCL tcl_mt5879_cn, standard android.settings.SETTINGS has no Activity; com.tcl.settings/.ui.MainActivity opens TCL's full side settings panel.
        val tclSettings = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName("com.tcl.settings", "com.tcl.settings.ui.MainActivity")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(tclSettings); true }.getOrDefault(false)) {
            return true
        }
        val fallback = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    fun openHomeSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { openSystemSettings(context) }
    }
}
