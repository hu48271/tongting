package com.tongting.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tongting.tv.TongTingApp
import com.tongting.tv.data.db.DailySummaryRow
import com.tongting.tv.data.db.EpisodeStatRow
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.db.StudyPlanEntity
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.data.prefs.HomeMode
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.data.prefs.SourceFilter
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.ExtendResult
import com.tongting.tv.domain.PlanPreset
import com.tongting.tv.domain.PlanScheduler
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.domain.ScanReport
import com.tongting.tv.domain.ScheduledEpisodeItem
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppEntry
import com.tongting.tv.domain.apps.InstalledAppsCatalog
import com.tongting.tv.domain.wallpaper.WallpaperFiles
import com.tongting.tv.guard.GuardSetup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaybackRequest(
    val queue: List<MediaEpisodeEntity>,
    val startIndex: Int = 0,
    val startInAudioOffMode: Boolean = false
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TongTingApp
    private val db = app.database
    val prefs = app.parentalPrefs
    val quotaManager = app.quotaManager
    val statsRecorder = app.statsRecorder
    val localAdminServer = app.localAdminServer
    val quarkAuthService = app.quarkAuthService
    val quarkDriveClient = app.quarkDriveClient

    val settings: StateFlow<ParentalSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        ParentalSettings()
    )

    val allCollections: StateFlow<List<MediaCollectionEntity>> = db.collectionDao().observeAll().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val enabledCollections: StateFlow<List<MediaCollectionEntity>> = db.collectionDao().observeEnabled().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val allEpisodes: StateFlow<List<MediaEpisodeEntity>> = db.episodeDao().observeAll().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val allPlans: StateFlow<List<StudyPlanEntity>> = db.studyPlanDao().observeAll().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val todayQuota: StateFlow<QuotaSnapshot?> = quotaManager.observeTodayQuota().stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        null
    )

    val recent7DaySummaries: StateFlow<List<DailySummaryRow>> = db.playbackLogDao()
        .observeDailySummariesSince(DateUtils.daysAgoKey(6))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val topEpisodeStats: StateFlow<List<EpisodeStatRow>> = db.episodeDao()
        .observeTopEpisodeStats(40)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayScheduledItems: StateFlow<List<ScheduledEpisodeItem>> = combine(
        allPlans,
        allCollections,
        allEpisodes
    ) { plans, collections, episodes ->
        val colMap = collections.associateBy { it.id }
        val epsByCol = episodes.groupBy { it.collectionId }
        val activePlans = plans.filter { it.isActive }
        activePlans.flatMap { plan ->
            val col = colMap[plan.collectionId] ?: return@flatMap emptyList()
            val eps = epsByCol[plan.collectionId].orEmpty()
            PlanScheduler.scheduleForDay(plan, col.title, eps)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _lastScanReport = MutableStateFlow<ScanReport?>(null)
    val lastScanReport: StateFlow<ScanReport?> = _lastScanReport.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _activePlayback = MutableStateFlow<PlaybackRequest?>(null)
    val activePlayback: StateFlow<PlaybackRequest?> = _activePlayback.asStateFlow()

    private val _adminServerUrl = MutableStateFlow<String?>(null)
    val adminServerUrl: StateFlow<String?> = _adminServerUrl.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppEntry>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppEntry>> = _installedApps.asStateFlow()

    private val _wallpaperFiles = MutableStateFlow(app.wallpaperRepository.currentSnapshot())
    val wallpaperFiles: StateFlow<WallpaperFiles> = _wallpaperFiles.asStateFlow()

    init {
        viewModelScope.launch {
            statsRecorder.maybeAutoAdvancePlans()
            startAdminServer()
            refreshInstalledApps()
            refreshBingWallpaper(force = false, silent = true)
        }
    }

    fun refreshBingWallpaper(force: Boolean = true, silent: Boolean = false) {
        viewModelScope.launch {
            app.wallpaperRepository.refreshBingDaily(force = force)
                .onSuccess { snap ->
                    _wallpaperFiles.value = snap
                    if (!silent) showToast("已更新必应每日精选壁纸")
                }
                .onFailure { err ->
                    if (!silent) showToast("更新必应壁纸失败：${err.message ?: "请检查网络"}")
                }
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _installedApps.value = InstalledAppsCatalog.loadApps(app)
        }
    }

    fun launchInstalledApp(entry: InstalledAppEntry, isParentTempUnlock: Boolean) {
        if (isParentTempUnlock) {
            GuardSetup.allowAppTemporarily(entry.packageName)
        }
        val ok = InstalledAppsCatalog.launch(app, entry)
        if (!ok) {
            showToast("无法启动「${entry.label}」")
        }
    }

    fun setWallpaperId(id: String) {
        viewModelScope.launch {
            prefs.setWallpaperId(id)
            showToast("护眼壁纸已切换")
        }
    }

    fun addAppTimeWindow(window: AppTimeWindow) {
        viewModelScope.launch {
            val current = prefs.getSettings().appTimeWindows.toMutableList()
            val unique = window.copy(id = java.util.UUID.randomUUID().toString().take(8))
            current.add(unique)
            prefs.setAppTimeWindows(current)
            showToast("已添加 App 开放时段：${unique.formatDays()} ${unique.formatRange()}")
        }
    }

    fun toggleAppTimeWindow(id: String) {
        viewModelScope.launch {
            val updated = prefs.getSettings().appTimeWindows.map {
                if (it.id == id) it.copy(enabled = !it.enabled) else it
            }
            prefs.setAppTimeWindows(updated)
        }
    }

    fun deleteAppTimeWindow(id: String) {
        viewModelScope.launch {
            val updated = prefs.getSettings().appTimeWindows.filterNot { it.id == id }
            prefs.setAppTimeWindows(updated)
            showToast("已删除该开放时段")
        }
    }

    fun clearAllAppTimeWindows() {
        viewModelScope.launch {
            prefs.setAppTimeWindows(emptyList())
            showToast("已恢复默认：全天锁定第三方 App，仅可看启蒙视频")
        }
    }

    fun toggleHideApp(packageName: String) {
        viewModelScope.launch {
            val cur = prefs.getSettings().hiddenAppPackages.toMutableSet()
            if (!cur.add(packageName)) cur.remove(packageName)
            prefs.setHiddenAppPackages(cur)
        }
    }

    fun toggleAlwaysBlockApp(packageName: String) {
        viewModelScope.launch {
            val cur = prefs.getSettings().alwaysBlockedAppPackages.toMutableSet()
            if (!cur.add(packageName)) cur.remove(packageName)
            prefs.setAlwaysBlockedAppPackages(cur)
        }
    }

    fun setGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setGuardOptions(enabled = enabled)
            showToast(if (enabled) "已开启休眠唤醒与桌面守护" else "已暂停桌面守护")
        }
    }

    fun setGuardFilterHomeKey(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setGuardOptions(filterHomeKey = enabled)
            showToast(if (enabled) "已开启拦截主页键（不闪原桌面）" else "已切回窗口拉回模式（遥控器零卡顿）")
        }
    }

    fun repairGuardBinding() {
        GuardSetup.ensureAccessibilityEnabled(app)
        GuardSetup.rebindIfStalled(app)
        showToast("已触发无障碍守护重绑，请稍候 2 秒查看状态")
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun startAdminServer() {
        runCatching {
            val url = localAdminServer.startAndGetUrl()
            _adminServerUrl.value = url
        }
    }

    fun triggerMediaScan() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val customPaths = prefs.getSettings().customScanPaths
                val report = app.mediaScanner.scanAll(customPaths)
                _lastScanReport.value = report
                showToast("本地扫描完成：发现 ${report.collectionCount} 个合集，共 ${report.episodeCount} 集")
            } catch (t: Throwable) {
                showToast("扫描失败：${t.message ?: "请检查存储权限"}")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun startPlayback(queue: List<MediaEpisodeEntity>, startIndex: Int, audioOff: Boolean) {
        if (queue.isEmpty()) return
        _activePlayback.value = PlaybackRequest(
            queue = queue,
            startIndex = startIndex.coerceIn(0, queue.lastIndex),
            startInAudioOffMode = audioOff
        )
    }

    fun clearPlayback() {
        _activePlayback.value = null
    }

    fun setHomeMode(mode: HomeMode) {
        viewModelScope.launch {
            prefs.setHomeMode(mode)
            showToast(if (mode == HomeMode.PLAN) "已切换为【计划模式】" else "已切换为【自由模式】")
        }
    }

    fun setSourceFilter(filter: SourceFilter) {
        viewModelScope.launch {
            prefs.setSourceFilter(filter)
        }
    }

    fun setDailyWatchLimit(minutes: Int) {
        viewModelScope.launch {
            prefs.setDailyWatchLimitMinutes(minutes)
            showToast("每日看屏限额已设为 $minutes 分钟")
        }
    }

    fun setCountAudioInLimit(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setCountAudioInLimit(enabled)
            showToast(if (enabled) "熏听将计入每日限额" else "熏听不消耗每日看屏限额")
        }
    }

    fun setElderQuickExtend(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setElderQuickExtend(enabled)
            showToast(if (enabled) "已开启老人长按快捷加时" else "已关闭老人快捷加时（仅密码加时）")
        }
    }

    fun setResumePlayback(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setResumePlayback(enabled)
            showToast(if (enabled) "已开启断点续播" else "已关闭断点续播（每次从头播放）")
        }
    }

    fun setQuarkPreferredQuality(quality: QuarkQuality) {
        viewModelScope.launch {
            prefs.setQuarkPreferredQuality(quality)
            showToast("夸克默认画质已设为：${quality.label}")
        }
    }

    fun logoutQuark() {
        viewModelScope.launch {
            quarkAuthService.logout()
            showToast("已退出夸克网盘账号")
        }
    }

    fun syncQuarkCollections() {
        viewModelScope.launch {
            showToast("正在同步已导入的夸克网盘合集...")
            runCatching { quarkDriveClient.syncAllQuarkCollections() }
                .onSuccess { showToast(it.summary) }
                .onFailure { showToast("同步失败：${it.message ?: "请检查网络或登录状态"}") }
        }
    }

    fun deleteQuarkCollection(collectionId: String) {
        viewModelScope.launch {
            quarkDriveClient.deleteQuarkCollection(collectionId)
            showToast("已移除该夸克合集")
        }
    }

    fun updatePin(newPin: List<DpadDirection>) {
        viewModelScope.launch {
            prefs.setPin(newPin)
            showToast("四位方向键密码已更新")
        }
    }

    fun addTemporaryMinutes(minutes: Int, isElderQuick: Boolean) {
        viewModelScope.launch {
            when (val res = quotaManager.addTemporaryMinutes(minutes, isElderQuick)) {
                is ExtendResult.Success -> showToast("已临时加时 +${res.addedMinutes} 分钟（今日累计加时 ${res.newTotalBonusMinutes} 分钟）")
                is ExtendResult.Denied -> showToast(res.reason)
            }
        }
    }

    fun createPlanFromPreset(collection: MediaCollectionEntity, preset: PlanPreset) {
        viewModelScope.launch {
            val plan = StudyPlanEntity(
                name = "${collection.title} · ${preset.title.substringBefore(" ")}",
                collectionId = collection.id,
                startEpisodeIndex = 1,
                endEpisodeIndex = collection.episodeCount,
                strategy = preset.strategy,
                batchSize = preset.batchSize,
                cycleDays = preset.cycleDays,
                reviewIntervalsCsv = preset.reviewIntervalsCsv,
                currentDay = 1,
                lastAdvancedDate = DateUtils.todayKey(),
                autoAdvanceByCalendar = false,
                isActive = true
            )
            db.studyPlanDao().insert(plan)
            prefs.setHomeMode(HomeMode.PLAN)
            showToast("已创建启蒙计划：${plan.name}")
        }
    }

    fun advancePlanDay(plan: StudyPlanEntity, delta: Int) {
        viewModelScope.launch {
            val nextDay = (plan.currentDay + delta).coerceAtLeast(1)
            db.studyPlanDao().updateProgress(plan.id, nextDay, DateUtils.todayKey())
            showToast("「${plan.name}」已调整到第 $nextDay 天")
        }
    }

    fun togglePlanActive(plan: StudyPlanEntity) {
        viewModelScope.launch {
            db.studyPlanDao().setActive(plan.id, !plan.isActive)
        }
    }

    fun deletePlan(planId: Long) {
        viewModelScope.launch {
            db.studyPlanDao().deleteById(planId)
            showToast("已删除该启蒙计划")
        }
    }

    fun toggleCollectionEnabled(col: MediaCollectionEntity) {
        viewModelScope.launch {
            db.collectionDao().setEnabled(col.id, !col.enabledInFreeMode)
        }
    }

    override fun onCleared() {
        super.onCleared()
        localAdminServer.stopSafely()
    }
}
