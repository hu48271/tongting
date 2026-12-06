package com.tongting.tv

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.guard.GuardSetup
import com.tongting.tv.ui.AppViewModel
import com.tongting.tv.ui.collection.CollectionScreen
import com.tongting.tv.ui.home.HomeScreen
import com.tongting.tv.ui.home.LibraryScreen
import com.tongting.tv.ui.home.TodayPlanScreen
import com.tongting.tv.ui.lock.DpadLockDialog
import com.tongting.tv.ui.lock.TimeUpLockScreen
import com.tongting.tv.ui.parent.ParentDashboardScreen
import com.tongting.tv.ui.player.PlayerScreen
import com.tongting.tv.ui.theme.TongTingColors
import com.tongting.tv.ui.theme.TongTingTheme
import kotlinx.coroutines.delay

private sealed interface TvRoute {
    data object Home : TvRoute
    data object TodayPlan : TvRoute
    data object Library : TvRoute
    data class Collection(val collectionId: String) : TvRoute
    data object Parent : TvRoute
    data object TimeUp : TvRoute
}

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()
    private var currentRouteRef: TvRoute = TvRoute.Home
    private var isPlayerOpenRef: Boolean = false
    private var backHandlerCallback: (() -> Unit)? = null
    private var playerKeyHandler: ((KeyEvent) -> Boolean)? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.triggerMediaScan()
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_MEDIA_MOUNTED || action == Intent.ACTION_MEDIA_UNMOUNTED) {
                viewModel.showToast("检测到 U 盘变动，正在自动刷新启蒙资源...")
                viewModel.triggerMediaScan()
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModel.refreshInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ensure guard service rebinds cleanly after APK upgrade on TCL Android 11
        GuardSetup.ensureAccessibilityEnabled(this)
        if (!GuardSetup.isGuardServiceRunning) {
            GuardSetup.rebindIfStalled(this)
        }

        // Strict Back interception: Home & TimeUpLock NEVER exit to the TV system!
        // Player Back is always dispatched straight to PlayerScreen's live handler (never dropped!).
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPlayerOpenRef) {
                    val handler = playerKeyHandler
                    if (handler != null) {
                        handler.invoke(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                    } else {
                        viewModel.clearPlayback()
                    }
                    return
                }
                when (currentRouteRef) {
                    TvRoute.Home, TvRoute.TimeUp -> {
                        // Intentionally swallowed: kids cannot press Back to exit the enlightenment launcher
                    }
                    TvRoute.TodayPlan, TvRoute.Library, is TvRoute.Collection, TvRoute.Parent -> {
                        backHandlerCallback?.invoke()
                    }
                }
            }
        })

        registerUsbReceiver()
        registerPackageReceiver()
        requestStoragePermissionsIfNeeded()

        setContent {
            TongTingTheme {
                TongTingTvRoot(
                    viewModel = viewModel,
                    onRouteChanged = { route, playerOpen, onBack ->
                        currentRouteRef = route
                        isPlayerOpenRef = playerOpen
                        backHandlerCallback = onBack
                        if (!playerOpen) playerKeyHandler = null
                    },
                    onRegisterPlayerKeyHandler = { handler ->
                        playerKeyHandler = handler
                    },
                    onRequestStoragePermission = { openAllFilesAccessOrRequest() }
                )
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isPlayerOpenRef) {
            val handler = playerKeyHandler
            if (handler != null && handler.invoke(event)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Extra safety net for FFALCON/TCL remotes sending ESCAPE or BACK directly on Home/Lock
        if ((keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) &&
            !isPlayerOpenRef &&
            (currentRouteRef == TvRoute.Home || currentRouteRef == TvRoute.TimeUp)
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addDataScheme("file")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(usbReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(usbReceiver, filter)
            }
        }
    }

    private fun requestStoragePermissionsIfNeeded() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms)
    }

    private fun openAllFilesAccessOrRequest() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }.onFailure {
                requestStoragePermissionsIfNeeded()
            }
        } else {
            requestStoragePermissionsIfNeeded()
        }
    }

    override fun onResume() {
        super.onResume()
        GuardSetup.isHomeActivityInFront = true
        GuardSetup.clearTemporaryOverrides()
    }

    override fun onPause() {
        super.onPause()
        GuardSetup.isHomeActivityInFront = false
    }

    private fun registerPackageReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(packageReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(packageReceiver, filter)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(usbReceiver) }
        runCatching { unregisterReceiver(packageReceiver) }
    }
}

@Composable
private fun TongTingTvRoot(
    viewModel: AppViewModel,
    onRouteChanged: (TvRoute, Boolean, () -> Unit) -> Unit,
    onRegisterPlayerKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val allCollections by viewModel.allCollections.collectAsState()
    val enabledCollections by viewModel.enabledCollections.collectAsState()
    val allEpisodes by viewModel.allEpisodes.collectAsState()
    val allPlans by viewModel.allPlans.collectAsState()
    val scheduledItems by viewModel.todayScheduledItems.collectAsState()
    val quota by viewModel.todayQuota.collectAsState()
    val summaries by viewModel.recent7DaySummaries.collectAsState()
    val episodeStats by viewModel.topEpisodeStats.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val lastScanReport by viewModel.lastScanReport.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val activePlayback by viewModel.activePlayback.collectAsState()
    val adminServerUrl by viewModel.adminServerUrl.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()
    val wallpaperFiles by viewModel.wallpaperFiles.collectAsState()

    var route by remember { mutableStateOf<TvRoute>(TvRoute.Home) }
    var showParentPinDialog by remember { mutableStateOf(false) }

    fun openQueueWithQuotaCheck(queue: List<com.tongting.tv.data.db.MediaEpisodeEntity>, startIndex: Int, audioOff: Boolean) {
        if (queue.isEmpty()) {
            viewModel.showToast("暂无可播放内容，请先导入夸克网盘或扫描本地视频")
            return
        }
        val q = quota
        val blocked = q != null && (
            q.isInSleepWindow || (q.isTimeUp && (!audioOff || q.countAudioInLimit))
            )
        if (blocked) {
            route = TvRoute.TimeUp
        } else {
            viewModel.startPlayback(queue, startIndex, audioOff)
        }
    }

    // Keep Activity back-interception state synchronized
    LaunchedEffect(route, activePlayback) {
        onRouteChanged(route, activePlayback != null) {
            route = when (route) {
                is TvRoute.Collection -> TvRoute.Library
                else -> TvRoute.Home
            }
        }
    }

    // Automatically dismiss TimeUp lock screen when parent/elder grants extra minutes!
    LaunchedEffect(quota?.shouldLockVideo, route) {
        if (route == TvRoute.TimeUp && quota != null && !quota!!.shouldLockVideo) {
            route = TvRoute.Home
        }
    }

    // Auto-clear floating toast after 3.5 seconds
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3500L)
            viewModel.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val playback = activePlayback
        if (playback != null) {
            PlayerScreen(
                queue = playback.queue,
                startIndex = playback.startIndex,
                startInAudioOffMode = playback.startInAudioOffMode,
                autoPlayNext = settings.autoPlayNext,
                audioOffLoopPlaylist = settings.audioOffLoopPlaylist,
                resumePlaybackEnabled = settings.resumePlaybackEnabled,
                preferredQuarkQuality = settings.quarkPreferredQuality,
                expectedPin = settings.pin,
                quarkDriveClient = viewModel.quarkDriveClient,
                quota = quota,
                statsRecorder = viewModel.statsRecorder,
                onRegisterKeyHandler = onRegisterPlayerKeyHandler,
                onExit = { viewModel.clearPlayback() },
                onTimeUp = {
                    viewModel.clearPlayback()
                    route = TvRoute.TimeUp
                }
            )
        } else {
            when (val current = route) {
                TvRoute.Home -> HomeScreen(
                    homeMode = settings.homeMode,
                    wallpaperId = settings.wallpaperId,
                    wallpaperFiles = wallpaperFiles,
                    expectedPin = settings.pin,
                    appTimeWindows = settings.appTimeWindows,
                    hiddenAppPackages = settings.hiddenAppPackages,
                    alwaysBlockedAppPackages = settings.alwaysBlockedAppPackages,
                    installedApps = installedApps,
                    quota = quota,
                    scheduledItems = scheduledItems,
                    collections = enabledCollections,
                    allEpisodes = allEpisodes,
                    onOpenTodayPlan = { route = TvRoute.TodayPlan },
                    onOpenLibrary = { route = TvRoute.Library },
                    onStartAudioOffNow = {
                        val audioQueue = if (scheduledItems.isNotEmpty()) {
                            scheduledItems.map { it.episode }
                        } else {
                            allEpisodes.take(20)
                        }
                        openQueueWithQuotaCheck(audioQueue, 0, true)
                    },
                    onLaunchInstalledApp = { app, tempUnlock -> viewModel.launchInstalledApp(app, tempUnlock) },
                    onRequestParentAccess = { showParentPinDialog = true }
                )

                TvRoute.TodayPlan -> TodayPlanScreen(
                    wallpaperId = settings.wallpaperId,
                    wallpaperFiles = wallpaperFiles,
                    scheduledItems = scheduledItems,
                    onBack = { route = TvRoute.Home },
                    onPlayQueue = { qList, idx, audioOff -> openQueueWithQuotaCheck(qList, idx, audioOff) },
                    onOpenLibrary = { route = TvRoute.Library },
                    onRequestParentAccess = { showParentPinDialog = true }
                )

                TvRoute.Library -> LibraryScreen(
                    wallpaperId = settings.wallpaperId,
                    wallpaperFiles = wallpaperFiles,
                    sourceFilter = settings.sourceFilter,
                    collections = enabledCollections,
                    onSelectSourceFilter = { viewModel.setSourceFilter(it) },
                    onOpenCollection = { col -> route = TvRoute.Collection(col.id) },
                    onBack = { route = TvRoute.Home },
                    onRequestParentAccess = { showParentPinDialog = true }
                )

                is TvRoute.Collection -> {
                    val col = allCollections.firstOrNull { it.id == current.collectionId }
                    if (col == null) {
                        route = TvRoute.Library
                    } else {
                        val eps = remember(allEpisodes, col.id) {
                            allEpisodes.filter { it.collectionId == col.id }.sortedBy { it.episodeIndex }
                        }
                        CollectionScreen(
                            collection = col,
                            episodes = eps,
                            onBack = { route = TvRoute.Library },
                            onPlayQueue = { queue, startIndex, audioOff ->
                                openQueueWithQuotaCheck(queue, startIndex, audioOff)
                            }
                        )
                    }
                }

                TvRoute.TimeUp -> {
                    val q = quota
                    if (q == null) {
                        route = TvRoute.Home
                    } else {
                        val todayQueue = remember(scheduledItems, allEpisodes) {
                            if (scheduledItems.isNotEmpty()) scheduledItems.map { it.episode }
                            else allEpisodes.take(10)
                        }
                        TimeUpLockScreen(
                            quota = q,
                            expectedPin = settings.pin,
                            canStartAudioOffToday = todayQueue.isNotEmpty(),
                            onStartAudioOffToday = {
                                viewModel.startPlayback(todayQueue, 0, true)
                            },
                            onExtendMinutes = { minutes, isElder ->
                                viewModel.addTemporaryMinutes(minutes, isElder)
                            },
                            onOpenParentDashboard = { route = TvRoute.Parent }
                        )
                    }
                }

                TvRoute.Parent -> ParentDashboardScreen(
                    settings = settings,
                    quota = quota,
                    collections = allCollections,
                    installedApps = installedApps,
                    plans = allPlans,
                    summaries = summaries,
                    episodeStats = episodeStats,
                    isScanning = isScanning,
                    lastScanReport = lastScanReport,
                    adminServerUrl = adminServerUrl,
                    quarkAuthService = viewModel.quarkAuthService,
                    quarkDriveClient = viewModel.quarkDriveClient,
                    onBack = { route = TvRoute.Home },
                    onSetHomeMode = { viewModel.setHomeMode(it) },
                    onSetDailyLimit = { viewModel.setDailyWatchLimit(it) },
                    onSetCountAudioInLimit = { viewModel.setCountAudioInLimit(it) },
                    onSetElderQuickExtend = { viewModel.setElderQuickExtend(it) },
                    onSetResumePlayback = { viewModel.setResumePlayback(it) },
                    onSetQuarkQuality = { viewModel.setQuarkPreferredQuality(it) },
                    onSyncQuark = { viewModel.syncQuarkCollections() },
                    onDeleteQuarkCollection = { viewModel.deleteQuarkCollection(it) },
                    onLogoutQuark = { viewModel.logoutQuark() },
                    onSelectWallpaper = { viewModel.setWallpaperId(it) },
                    onRefreshBingWallpaper = { viewModel.refreshBingWallpaper(force = true, silent = false) },
                    onAddPresetWindow = { viewModel.addAppTimeWindow(it) },
                    onToggleWindow = { viewModel.toggleAppTimeWindow(it) },
                    onDeleteWindow = { viewModel.deleteAppTimeWindow(it) },
                    onClearAllWindows = { viewModel.clearAllAppTimeWindows() },
                    onToggleHideApp = { viewModel.toggleHideApp(it) },
                    onToggleBlockApp = { viewModel.toggleAlwaysBlockApp(it) },
                    onToggleGuardEnabled = { viewModel.setGuardEnabled(it) },
                    onToggleFilterHomeKey = { viewModel.setGuardFilterHomeKey(it) },
                    onRepairGuard = { viewModel.repairGuardBinding() },
                    onAddTemporaryMinutes = { viewModel.addTemporaryMinutes(it, false) },
                    onUpdatePin = { viewModel.updatePin(it) },
                    onScanMedia = { viewModel.triggerMediaScan() },
                    onCreatePlanPreset = { col, preset -> viewModel.createPlanFromPreset(col, preset) },
                    onAdvancePlan = { plan, delta -> viewModel.advancePlanDay(plan, delta) },
                    onTogglePlanActive = { viewModel.togglePlanActive(it) },
                    onDeletePlan = { viewModel.deletePlan(it) },
                    onToggleCollectionEnabled = { viewModel.toggleCollectionEnabled(it) },
                    onRequestStoragePermission = onRequestStoragePermission,
                    onToast = { viewModel.showToast(it) }
                )
            }
        }

        if (showParentPinDialog) {
            DpadLockDialog(
                expectedPin = settings.pin,
                title = "进入家长后台",
                onUnlocked = {
                    showParentPinDialog = false
                    route = TvRoute.Parent
                },
                onDismiss = { showParentPinDialog = false }
            )
        }

        // Floating toast notification
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xEB1E293B),
                shadowElevation = 12.dp
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    color = TongTingColors.WarmAmber,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
            }
        }
    }
}
