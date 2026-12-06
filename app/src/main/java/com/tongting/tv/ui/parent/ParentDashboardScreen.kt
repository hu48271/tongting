package com.tongting.tv.ui.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.db.DailySummaryRow
import com.tongting.tv.data.db.EpisodeStatRow
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.StudyPlanEntity
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.data.prefs.HomeMode
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.PlanPreset
import com.tongting.tv.domain.PlanScheduler
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.domain.ScanReport
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppEntry
import com.tongting.tv.domain.quark.QuarkAuthService
import com.tongting.tv.domain.quark.QuarkDriveClient
import com.tongting.tv.launcher.SystemLauncherHelper
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.lock.DpadPinSetupDialog
import com.tongting.tv.ui.theme.TongTingColors

private enum class ParentTab(val label: String) {
    CONTROL("🏠 控制"),
    APPS_GUARD("🛡 桌面与App"),
    QUARK("☁️ 夸克"),
    PLANS("📅 计划"),
    REPORTS("📊 报告"),
    LIBRARY("📁 本地"),
    PHONE("📱 手机")
}

@Composable
fun ParentDashboardScreen(
    settings: ParentalSettings,
    quota: QuotaSnapshot?,
    collections: List<MediaCollectionEntity>,
    installedApps: List<InstalledAppEntry>,
    plans: List<StudyPlanEntity>,
    summaries: List<DailySummaryRow>,
    episodeStats: List<EpisodeStatRow>,
    isScanning: Boolean,
    lastScanReport: ScanReport?,
    adminServerUrl: String?,
    quarkAuthService: QuarkAuthService,
    quarkDriveClient: QuarkDriveClient,
    onBack: () -> Unit,
    onSetHomeMode: (HomeMode) -> Unit,
    onSetDailyLimit: (Int) -> Unit,
    onSetCountAudioInLimit: (Boolean) -> Unit,
    onSetElderQuickExtend: (Boolean) -> Unit,
    onSetResumePlayback: (Boolean) -> Unit,
    onSetQuarkQuality: (QuarkQuality) -> Unit,
    onSyncQuark: () -> Unit,
    onDeleteQuarkCollection: (String) -> Unit,
    onLogoutQuark: () -> Unit,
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
    onRepairGuard: () -> Unit,
    onAddTemporaryMinutes: (Int) -> Unit,
    onUpdatePin: (List<DpadDirection>) -> Unit,
    onScanMedia: () -> Unit,
    onCreatePlanPreset: (MediaCollectionEntity, PlanPreset) -> Unit,
    onAdvancePlan: (StudyPlanEntity, Int) -> Unit,
    onTogglePlanActive: (StudyPlanEntity) -> Unit,
    onDeletePlan: (Long) -> Unit,
    onToggleCollectionEnabled: (MediaCollectionEntity) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(ParentTab.CONTROL) }
    var showPinSetup by remember { mutableStateOf(false) }
    var creatingPlanForCollection by remember { mutableStateOf<MediaCollectionEntity?>(null) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TongTingColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 24.dp)
        ) {
            // Header + Tab bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvActionButton(
                        text = "← 返回儿童桌面",
                        onClick = onBack,
                        modifier = Modifier.focusRequester(firstFocus),
                        padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    )
                    Text(
                        text = "家长管理后台",
                        color = TongTingColors.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ParentTab.entries.forEach { tab ->
                        TvActionButton(
                            text = tab.label,
                            accent = activeTab == tab,
                            fontSize = 15.sp,
                            padding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                            onClick = { activeTab = tab }
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    ParentTab.CONTROL -> ControlTab(
                        settings = settings,
                        quota = quota,
                        isDefaultHome = SystemLauncherHelper.isDefaultHomeApp(context),
                        onSetHomeMode = onSetHomeMode,
                        onSetDailyLimit = onSetDailyLimit,
                        onSetCountAudioInLimit = onSetCountAudioInLimit,
                        onSetElderQuickExtend = onSetElderQuickExtend,
                        onAddTemporaryMinutes = onAddTemporaryMinutes,
                        onOpenPinSetup = { showPinSetup = true },
                        onExitToSystemLauncher = {
                            if (!SystemLauncherHelper.openOriginalTvLauncher(context)) {
                                onToast("未检测到其他电视桌面，将为您打开系统设置")
                                SystemLauncherHelper.openSystemSettings(context)
                            }
                        },
                        onOpenSystemSettings = { SystemLauncherHelper.openSystemSettings(context) },
                        onOpenHomeSettings = { SystemLauncherHelper.openHomeSettings(context) }
                    )

                    ParentTab.APPS_GUARD -> AppsGuardTabContent(
                        settings = settings,
                        installedApps = installedApps,
                        onSelectWallpaper = onSelectWallpaper,
                        onRefreshBingWallpaper = onRefreshBingWallpaper,
                        onAddPresetWindow = onAddPresetWindow,
                        onToggleWindow = onToggleWindow,
                        onDeleteWindow = onDeleteWindow,
                        onClearAllWindows = onClearAllWindows,
                        onToggleHideApp = onToggleHideApp,
                        onToggleBlockApp = onToggleBlockApp,
                        onToggleGuardEnabled = onToggleGuardEnabled,
                        onToggleFilterHomeKey = onToggleFilterHomeKey,
                        onRepairGuard = onRepairGuard
                    )

                    ParentTab.QUARK -> QuarkTabContent(
                        settings = settings,
                        quarkCollections = collections.filter { it.sourceType == MediaCollectionEntity.SOURCE_QUARK },
                        quarkAuthService = quarkAuthService,
                        quarkDriveClient = quarkDriveClient,
                        adminServerUrl = adminServerUrl,
                        onSelectQuality = onSetQuarkQuality,
                        onToggleResumePlayback = onSetResumePlayback,
                        onSyncAll = onSyncQuark,
                        onDeleteQuarkCollection = onDeleteQuarkCollection,
                        onLogout = onLogoutQuark,
                        onToast = onToast
                    )

                    ParentTab.PLANS -> PlansTab(
                        collections = collections,
                        plans = plans,
                        creatingPlanFor = creatingPlanForCollection,
                        onSelectCollectionForPlan = { creatingPlanForCollection = it },
                        onCancelCreate = { creatingPlanForCollection = null },
                        onConfirmPreset = { col, preset ->
                            onCreatePlanPreset(col, preset)
                            creatingPlanForCollection = null
                        },
                        onAdvancePlan = onAdvancePlan,
                        onTogglePlanActive = onTogglePlanActive,
                        onDeletePlan = onDeletePlan
                    )

                    ParentTab.REPORTS -> ReportTabContent(
                        quota = quota,
                        summaries = summaries,
                        episodeStats = episodeStats
                    )

                    ParentTab.LIBRARY -> LibraryTab(
                        collections = collections,
                        isScanning = isScanning,
                        lastScanReport = lastScanReport,
                        onScanMedia = onScanMedia,
                        onToggleCollectionEnabled = onToggleCollectionEnabled,
                        onRequestStoragePermission = onRequestStoragePermission
                    )

                    ParentTab.PHONE -> PhoneAdminTab(adminServerUrl = adminServerUrl)
                }
            }
        }

        if (showPinSetup) {
            DpadPinSetupDialog(
                onPinSaved = { newPin ->
                    showPinSetup = false
                    onUpdatePin(newPin)
                },
                onDismiss = { showPinSetup = false }
            )
        }
    }
}

@Composable
private fun ControlTab(
    settings: ParentalSettings,
    quota: QuotaSnapshot?,
    isDefaultHome: Boolean,
    onSetHomeMode: (HomeMode) -> Unit,
    onSetDailyLimit: (Int) -> Unit,
    onSetCountAudioInLimit: (Boolean) -> Unit,
    onSetElderQuickExtend: (Boolean) -> Unit,
    onAddTemporaryMinutes: (Int) -> Unit,
    onOpenPinSetup: () -> Unit,
    onExitToSystemLauncher: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onOpenHomeSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Row 1: Home Mode + Instant Temporary Extension
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            SectionCard(title = "📅 桌面模式切换", modifier = Modifier.weight(1f)) {
                Text(
                    text = "计划模式只显示今日课表；娃看熟后再切自由模式探索全部合集。",
                    color = TongTingColors.TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvActionButton(
                        text = "📅 计划模式（推荐）",
                        accent = settings.homeMode == HomeMode.PLAN,
                        onClick = { onSetHomeMode(HomeMode.PLAN) }
                    )
                    TvActionButton(
                        text = "🌈 自由模式",
                        teal = settings.homeMode == HomeMode.FREE,
                        onClick = { onSetHomeMode(HomeMode.FREE) }
                    )
                }
            }

            SectionCard(title = "⏱ 今日临时加时（立即生效）", modifier = Modifier.weight(1f)) {
                val remText = quota?.let { DateUtils.formatDurationMinutes(it.remainingSeconds) } ?: "--"
                val bonusText = quota?.bonusMinutes ?: 0
                Text(
                    text = "今日剩余：$remText · 已加时：$bonusText 分钟",
                    color = TongTingColors.WarmAmber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvActionButton(text = "+5 分钟", accent = true, onClick = { onAddTemporaryMinutes(5) })
                    TvActionButton(text = "+15 分钟", accent = true, onClick = { onAddTemporaryMinutes(15) })
                    TvActionButton(text = "+30 分钟", accent = true, onClick = { onAddTemporaryMinutes(30) })
                }
            }
        }

        // Row 2: Daily screen-time limit & Elder settings
        SectionCard(title = "👀 每日护眼时长上限（当前：${settings.dailyWatchLimitMinutes} 分钟）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(15, 30, 45, 60, 90, 120).forEach { min ->
                    TvActionButton(
                        text = "${min} 分钟",
                        accent = settings.dailyWatchLimitMinutes == min,
                        padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        onClick = { onSetDailyLimit(min) }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvActionButton(
                    text = if (settings.countAudioInLimit) "🎧 熏听计入限时：已开启（点此关闭）" else "🎧 熏听不耗看屏时长（护眼推荐）",
                    teal = !settings.countAudioInLimit,
                    onClick = { onSetCountAudioInLimit(!settings.countAudioInLimit) }
                )
                TvActionButton(
                    text = if (settings.elderQuickExtendEnabled) "👴 老人长按快捷加时：已开启" else "👴 老人长按快捷加时：已关闭",
                    accent = settings.elderQuickExtendEnabled,
                    onClick = { onSetElderQuickExtend(!settings.elderQuickExtendEnabled) }
                )
            }
        }

        // Row 3: Security & FFALCON TV System exit
        SectionCard(title = "🔒 密码锁与雷鸟系统出口") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatusPill(
                    text = if (isDefaultHome) "已设为默认开机桌面 ✓" else "未设为默认桌面（可用随附 ADB 脚本锁定）",
                    backgroundColor = if (isDefaultHome) Color(0xFF133824) else TongTingColors.WarmAmberSoft,
                    textColor = if (isDefaultHome) TongTingColors.SuccessGreen else TongTingColors.WarmAmber
                )
                Text(
                    text = "当前方向键密码：已设 4 位盲按密码",
                    color = TongTingColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvActionButton(
                    text = "🔐 修改 4 位方向键密码",
                    onClick = onOpenPinSetup
                )
                TvActionButton(
                    text = "📺 切回雷鸟原桌面",
                    danger = true,
                    onClick = onExitToSystemLauncher
                )
                TvActionButton(
                    text = "⚙ 打开电视系统设置",
                    onClick = onOpenSystemSettings
                )
                TvActionButton(
                    text = "🏠 默认桌面设置",
                    onClick = onOpenHomeSettings
                )
            }
        }
    }
}

@Composable
private fun PlansTab(
    collections: List<MediaCollectionEntity>,
    plans: List<StudyPlanEntity>,
    creatingPlanFor: MediaCollectionEntity?,
    onSelectCollectionForPlan: (MediaCollectionEntity) -> Unit,
    onCancelCreate: () -> Unit,
    onConfirmPreset: (MediaCollectionEntity, PlanPreset) -> Unit,
    onAdvancePlan: (StudyPlanEntity, Int) -> Unit,
    onTogglePlanActive: (StudyPlanEntity) -> Unit,
    onDeletePlan: (Long) -> Unit
) {
    if (creatingPlanFor != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TvActionButton(text = "← 取消", onClick = onCancelCreate)
                Text(
                    text = "为「${creatingPlanFor.title}」（共 ${creatingPlanFor.episodeCount} 集）选择启蒙模板",
                    color = TongTingColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(18.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(PlanScheduler.presets, key = { it.id }) { preset ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = TongTingColors.Surface
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.title, color = TongTingColors.WarmAmber, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(preset.subtitle, color = TongTingColors.TextSecondary, fontSize = 14.sp)
                            }
                            TvActionButton(
                                text = "使用此模板",
                                accent = true,
                                onClick = { onConfirmPreset(creatingPlanFor, preset) }
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        // Left: Active & saved plans
        Column(modifier = Modifier.weight(1.25f)) {
            Text(
                text = "已配置的启蒙计划（${plans.size}）",
                color = TongTingColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            if (plans.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TongTingColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "还没有启蒙计划。在右侧点击任意动画/音频合集，即可一键套用「庆爸 7 天循环」模板；\n也可切到【📱 手机扫码】用手机精细自定义循环天数与起止集数。",
                        color = TongTingColors.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(plans, key = { it.id }) { plan ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = TongTingColors.Surface
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = plan.name,
                                        color = TongTingColors.TextPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    StatusPill(
                                        text = if (plan.isActive) "进行中 · 第 ${plan.currentDay} 天" else "已暂停",
                                        backgroundColor = if (plan.isActive) Color(0xFF133824) else TongTingColors.SurfaceElevated,
                                        textColor = if (plan.isActive) TongTingColors.SuccessGreen else TongTingColors.TextSecondary
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (plan.strategy == StudyPlanEntity.STRATEGY_SLIDING_WINDOW) {
                                        "滚动推进 · 每天 ${plan.batchSize} 集新课 · 复习前 ${plan.reviewIntervalsCsv} 集"
                                    } else {
                                        "批次循环 · 每批 ${plan.batchSize} 集连看 ${plan.cycleDays} 天 · 回炉间隔 ${plan.reviewIntervalsCsv} 天"
                                    },
                                    color = TongTingColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TvActionButton(
                                        text = "⬅ 上一天",
                                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        fontSize = 14.sp,
                                        onClick = { onAdvancePlan(plan, -1) }
                                    )
                                    TvActionButton(
                                        text = "➡ 推进到下一天",
                                        accent = true,
                                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        fontSize = 14.sp,
                                        onClick = { onAdvancePlan(plan, 1) }
                                    )
                                    TvActionButton(
                                        text = if (plan.isActive) "暂停" else "启用",
                                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        fontSize = 14.sp,
                                        onClick = { onTogglePlanActive(plan) }
                                    )
                                    TvActionButton(
                                        text = "删除",
                                        danger = true,
                                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        fontSize = 14.sp,
                                        onClick = { onDeletePlan(plan.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right: Quick create from collections
        Column(modifier = Modifier.weight(0.75f)) {
            Text(
                text = "快速新建计划（选择合集）",
                color = TongTingColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            if (collections.isEmpty()) {
                Text(
                    text = "请先在【📁 片库扫描】中扫描本地或 U 盘视频文件夹",
                    color = TongTingColors.TextSecondary,
                    fontSize = 14.sp
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(collections, key = { it.id }) { col ->
                        TvActionButton(
                            text = "+ ${col.title}（${col.episodeCount} 集）",
                            onClick = { onSelectCollectionForPlan(col) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(
    collections: List<MediaCollectionEntity>,
    isScanning: Boolean,
    lastScanReport: ScanReport?,
    onScanMedia: () -> Unit,
    onToggleCollectionEnabled: (MediaCollectionEntity) -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "本地存储与外接 U 盘片库（已发现 ${collections.size} 个合集）",
                    color = TongTingColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                val info = lastScanReport?.let {
                    "上次扫描路径：${it.scannedRoots.joinToString(" , ").ifBlank { "无可读目录" }}"
                } ?: "插上 U 盘后自动识别文件夹，每个文件夹即一个启蒙合集"
                Text(text = info, color = TongTingColors.TextSecondary, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvActionButton(
                    text = if (isScanning) "正在扫描中..." else "🔄 立即扫描本地/U盘",
                    accent = true,
                    enabled = !isScanning,
                    onClick = onScanMedia
                )
                TvActionButton(
                    text = "🔓 存储权限授权",
                    onClick = onRequestStoragePermission
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(collections, key = { it.id }) { col ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TongTingColors.Surface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${col.title}（${col.episodeCount} 集）",
                                color = TongTingColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = col.folderPath,
                                color = TongTingColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        TvActionButton(
                            text = if (col.enabledInFreeMode) "自由模式：显示" else "自由模式：已隐藏",
                            teal = col.enabledInFreeMode,
                            fontSize = 14.sp,
                            padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            onClick = { onToggleCollectionEnabled(col) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneAdminTab(adminServerUrl: String?) {
    val qrBitmap = remember(adminServerUrl) {
        adminServerUrl?.let { QrCodeHelper.generate(it, 420) }
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            modifier = Modifier.size(300.dp)
        ) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "手机扫码配课二维码",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("请确保电视已连接 Wi-Fi", color = Color.Black, fontSize = 16.sp)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "📱 手机连同一 Wi-Fi 扫码管理",
                color = TongTingColors.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "访问地址：${adminServerUrl ?: "未获取到局域网 IP"}",
                color = TongTingColors.WarmAmber,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "• 无需安装手机 App，微信/浏览器扫码即开\n" +
                    "• 精细配置启蒙计划：自由设起止集数、循环天数、间隔复习天数、预览未来 7 天课表\n" +
                    "• 远程切换【计划模式 / 自由模式】、远程一键临时加时 +5 / +15 / +30 分钟\n" +
                    "• 查看完整学习报告柱状图与每集刷遍数，支持一键导出 CSV 报表\n" +
                    "• 修改四位方向键密码与每日护眼限时规则",
                color = TongTingColors.TextSecondary,
                fontSize = 16.sp,
                lineHeight = 28.sp
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = TongTingColors.Surface
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = title,
                color = TongTingColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
