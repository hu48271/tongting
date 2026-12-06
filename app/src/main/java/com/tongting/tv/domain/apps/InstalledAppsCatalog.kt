package com.tongting.tv.domain.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val component: ComponentName,
    val isLeanback: Boolean,
    val isSystemApp: Boolean,
    val iconBitmap: Bitmap?,
    val morandiTopColor: Int,
    val morandiBottomColor: Int
) {
    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(if (isLeanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
        component = this@InstalledAppEntry.component
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }
}

/**
 * Loads launchable TV & Android apps with strictly uniform Morandi matte 16:9 tile art.
 */
object InstalledAppsCatalog {

    private val excludedPackages = setOf(
        "com.tcl.cyberui",
        "com.tcl.tvlauncher",
        "com.tcl.launcher",
        "com.ffalcon.launcher",
        "com.google.android.tvlauncher",
        "com.android.tv.launcher",
        "com.android.tv.settings"
    )

    /**
     * Built-in TCL/FFALCON utility/bloatware packages hidden by default on the Home screen
     * (parents can still un-hide any of them anytime in Parent Backend or LAN Phone Admin).
     */
    val defaultHiddenNoisePackages: Set<String> = setOf(
        "com.tcl.playskill",
        "com.tcl.usercenter",
        "com.tcl.c2dm.client",
        "com.tcl.weixin",
        "com.tcl.videocall",
        "com.tcl.t_solo",
        "com.tcl.appreciate.art",
        "com.tcl.wholenetsearch",
        "com.tcl.browser",
        "com.tcl.walleve",
        "com.tcl.guard",
        "com.tcl.MultiScreenInteraction_TV",
        "com.tcl.common.weather",
        "com.tcl.tvsmartalbum",
        "com.tcl.settings",
        "com.tcl.message",
        "com.tcl.appmarket2",
        "com.tcl.gamecenter",
        "com.tcl.tvweishi",
        "com.tcl.miracast",
        "com.tcl.versionUpdateApp",
        "com.kookong.tvplus",
        "com.android.documentsui",
        "com.android.settings"
    )

    fun isDefaultHiddenNoiseApp(packageName: String, isSystemApp: Boolean): Boolean {
        if (packageName in defaultHiddenNoisePackages) return true
        if (isSystemApp && (packageName.startsWith("com.tcl.") || packageName.startsWith("com.ffalcon."))) {
            return true
        }
        return false
    }

    suspend fun loadApps(context: Context): List<InstalledAppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val map = linkedMapOf<String, Pair<ResolveInfo, Boolean>>()

        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        pm.queryIntentActivities(tvIntent, PackageManager.MATCH_ALL).forEach { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@forEach
            if (pkg != selfPkg && pkg !in excludedPackages && !map.containsKey(pkg)) {
                map[pkg] = ri to true
            }
        }

        val stdIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(stdIntent, PackageManager.MATCH_ALL).forEach { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@forEach
            if (pkg != selfPkg && pkg !in excludedPackages && !map.containsKey(pkg)) {
                map[pkg] = ri to false
            }
        }

        map.entries.mapNotNull { (pkg, pair) ->
            val (ri, isLeanback) = pair
            val actInfo = ri.activityInfo ?: return@mapNotNull null
            val appInfo = actInfo.applicationInfo ?: return@mapNotNull null
            val label = runCatching { ri.loadLabel(pm).toString().trim() }.getOrDefault(pkg).ifBlank { pkg }
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            val iconDrawable = runCatching {
                val res = pm.getResourcesForApplication(appInfo)
                val iconRes = actInfo.iconResource.takeIf { it != 0 } ?: appInfo.icon
                if (iconRes != 0) {
                    res.getDrawableForDensity(iconRes, 480, null) ?: ri.loadIcon(pm)
                } else {
                    ri.loadIcon(pm)
                }
            }.getOrNull() ?: runCatching { ri.loadIcon(pm) }.getOrNull()

            val morandiArt = TileArtBuilder.buildMorandiTileArt(
                packageName = pkg,
                iconDrawable = iconDrawable
            )

            InstalledAppEntry(
                packageName = pkg,
                label = label,
                component = ComponentName(pkg, actInfo.name),
                isLeanback = isLeanback,
                isSystemApp = isSystem,
                iconBitmap = morandiArt.iconBitmap,
                morandiTopColor = morandiArt.gradientTopColor,
                morandiBottomColor = morandiArt.gradientBottomColor
            )
        }.sortedWith(
            compareBy<InstalledAppEntry> { it.isSystemApp }
                .thenBy { it.label.lowercase() }
        )
    }

    fun launch(context: Context, entry: InstalledAppEntry): Boolean {
        return runCatching {
            context.startActivity(entry.launchIntent())
            true
        }.getOrElse {
            val fallback = context.packageManager.getLeanbackLaunchIntentForPackage(entry.packageName)
                ?: context.packageManager.getLaunchIntentForPackage(entry.packageName)
                ?: return false
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }
}
