package com.tongting.tv.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.domain.apps.AppSchedulePolicy
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppEntry
import com.tongting.tv.guard.GuardSetup
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.home.EyeCareWallpapers
import com.tongting.tv.ui.theme.TongTingColors

@Composable
fun AppsGuardTabContent(
    settings: ParentalSettings,
    installedApps: List<InstalledAppEntry>,
    onSelectWallpaper: (String) -> Unit,
    onRefreshBingWallpaper: () -> Unit,
    onAddPresetWindow: (AppTimeWindow) -> Unit,
    onToggleWindow: (String) -> Unit,
    onDeleteWindow: (String) -> Unit,
    onClearAllWindows: () -> Unit,
    onToggleHideApp: (String) -> Unit,
    onToggleBlockApp: (String) -> Unit,
    onToggleGuardEnabled: (Boolean) -> Unit,
    onToggleFilterHomeKey: (Boolean) -> Unit,
    onRepairGuard: () -> Unit
) {
    val context = LocalContext.current
    val guardRunning = GuardSetup.isGuardServiceRunning
    val revivalBound = GuardSetup.isNotificationListenerBound
    val hasWriteSecure = GuardSetup.hasWriteSecureSettings(context)

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        // Left column: Sleep/Wake Guard + Wallpapers + App Time Windows
        Column(
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. FFALCON Sleep/Wake Guard status
            Surface(shape = RoundedCornerShape(16.dp), color = TongTingColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🛡 雷鸟休眠唤醒 & 防逃逸守护", color = TongTingColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = if (guardRunning) "无障碍守护：运行中 ✓" else "无障碍守护：未绑定",
                            backgroundColor = if (guardRunning) Color(0xFF133824) else TongTingColors.WarmAmberSoft,
                            textColor = if (guardRunning) TongTingColors.SuccessGreen else TongTingColors.WarmAmber
                        )
                        StatusPill(
                            text = if (revivalBound) "待机复活：已就绪 ✓" else "待机复活：未授权",
                            backgroundColor = if (revivalBound) Color(0xFF133824) else TongTingColors.SurfaceElevated,
                            textColor = if (revivalBound) TongTingColors.SuccessGreen else TongTingColors.TextSecondary
                        )
                    }
                    Text(
                        text = if (guardRunning) {
                            "休眠再开、按主页键或超时停留在其他 App 时，会自动切回童听护眼桌面。"
                        } else {
                            "请在电脑上运行一次 setup_ffalcon_guard.ps1 完成授权，即可彻底解决休眠唤醒回原桌面问题。"
                        },
                        color = TongTingColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvActionButton(
                            text = if (settings.guardEnabled) "守护总开关：开" else "守护总开关：关",
                            teal = settings.guardEnabled,
                            fontSize = 13.sp,
                            padding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            onClick = { onToggleGuardEnabled(!settings.guardEnabled) }
                        )
                        StatusPill(
                            text = "待机自动退出守护：已开启 ✓",
                            backgroundColor = Color(0xFF133824),
                            textColor = TongTingColors.SuccessGreen
                        )
                        if (hasWriteSecure) {
                            TvActionButton(
                                text = "🔄 修复绑定",
                                fontSize = 13.sp,
                                padding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = onRepairGuard
                            )
                        }
                    }
                }
            }

            // 2. Aerial Wallpaper Picker (Bing Daily + 5 Atmospheric Mesh Gradients)
            Surface(shape = RoundedCornerShape(16.dp), color = TongTingColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🌄 桌面壁纸（必应每日精选 / 柔光渐变）", color = TongTingColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        TvActionButton(
                            text = "🔄 刷新必应图",
                            teal = true,
                            fontSize = 12.sp,
                            padding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                            onClick = onRefreshBingWallpaper
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EyeCareWallpapers.all.take(3).forEach { wp ->
                            TvActionButton(
                                text = wp.name,
                                accent = settings.wallpaperId == wp.id,
                                fontSize = 13.sp,
                                padding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = { onSelectWallpaper(wp.id) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EyeCareWallpapers.all.drop(3).forEach { wp ->
                            TvActionButton(
                                text = wp.name,
                                accent = settings.wallpaperId == wp.id,
                                fontSize = 13.sp,
                                padding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = { onSelectWallpaper(wp.id) }
                            )
                        }
                    }
                }
            }

            // 3. App Open Time Windows
            Surface(shape = RoundedCornerShape(16.dp), color = TongTingColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("⏰ 第三方 App 开放时间段（默认全天锁定，仅看启蒙视频）", color = TongTingColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "自定义精确分钟时段可在手机管理页（📱 手机端）快速配置；下方可一键套用常用时段：",
                        color = TongTingColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSchedulePolicy.quickPresets.forEach { preset ->
                            TvActionButton(
                                text = "+ ${preset.formatDays()} ${preset.formatRange()}",
                                accent = true,
                                fontSize = 12.sp,
                                padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = { onAddPresetWindow(preset) }
                            )
                        }
                    }

                    if (settings.appTimeWindows.isEmpty()) {
                        Text(
                            text = "当前：未设置任何开放时段（所有第三方 App 均已锁定，仅可看配置好的启蒙视频）",
                            color = TongTingColors.WarmAmber,
                            fontSize = 13.sp
                        )
                    } else {
                        settings.appTimeWindows.forEach { w ->
                            Surface(shape = RoundedCornerShape(12.dp), color = TongTingColors.Background) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${w.label} · ${w.formatRange()}", color = TongTingColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(w.formatDays(), color = TongTingColors.TextSecondary, fontSize = 12.sp)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TvActionButton(
                                            text = if (w.enabled) "已启用" else "已停用",
                                            teal = w.enabled,
                                            fontSize = 12.sp,
                                            padding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                            onClick = { onToggleWindow(w.id) }
                                        )
                                        TvActionButton(
                                            text = "删除",
                                            danger = true,
                                            fontSize = 12.sp,
                                            padding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                            onClick = { onDeleteWindow(w.id) }
                                        )
                                    }
                                }
                            }
                        }
                        TvActionButton(
                            text = "🔒 清空所有时段（恢复全天仅看启蒙视频）",
                            danger = true,
                            fontSize = 13.sp,
                            padding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            onClick = onClearAllWindows
                        )
                    }
                }
            }
        }

        // Right column: Installed TV App Visibility & Always-Block List
        Column(modifier = Modifier.weight(0.9f).fillMaxHeight()) {
            Text(
                text = "已安装应用管理（共 ${installedApps.size} 个）",
                color = TongTingColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "可隐藏不想出现在桌面的应用，或设为「永不开放」",
                color = TongTingColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(installedApps, key = { it.packageName }) { app ->
                    val hidden = app.packageName in settings.hiddenAppPackages
                    val blocked = app.packageName in settings.alwaysBlockedAppPackages
                    Surface(shape = RoundedCornerShape(12.dp), color = TongTingColors.Surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    color = TongTingColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    color = TongTingColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TvActionButton(
                                    text = if (hidden) "已隐藏" else "显示",
                                    teal = !hidden,
                                    fontSize = 12.sp,
                                    padding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                                    onClick = { onToggleHideApp(app.packageName) }
                                )
                                TvActionButton(
                                    text = if (blocked) "永不开放" else "按时段",
                                    danger = blocked,
                                    fontSize = 12.sp,
                                    padding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                                    onClick = { onToggleBlockApp(app.packageName) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
