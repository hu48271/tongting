package com.tongting.tv.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.data.prefs.HomeMode
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.domain.ScheduledEpisodeItem
import com.tongting.tv.domain.apps.AppSchedulePolicy
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppEntry
import com.tongting.tv.domain.wallpaper.WallpaperFiles
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.lock.DpadLockDialog
import com.tongting.tv.ui.theme.TongTingColors
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private enum class CoreTileGlyph {
    TODAY_PLAN,
    LIBRARY,
    AUDIO_OFF
}

/**
 * Aerial / Apple TV inspired minimal Morandi eye-care launcher:
 * - Upper viewport: full-bleed Bing Daily / atmospheric wallpaper + bold top-left clock & date + minimal top-right icons.
 * - Bottom floating frosted glass dock: strictly 5 equal-width 16:9 full-bleed Morandi matte tiles
 *   (Today's Enlightenment / Full Video Library / Screen-Off Listening / 2 Pinned TV Apps) with integrated labels.
 * - One press Down: clean 5-column grid of all visible installed TV apps in the exact same Morandi matte language.
 */
@Composable
fun HomeScreen(
    homeMode: HomeMode,
    wallpaperId: String,
    wallpaperFiles: WallpaperFiles,
    expectedPin: List<DpadDirection>,
    appTimeWindows: List<AppTimeWindow>,
    hiddenAppPackages: Set<String>,
    alwaysBlockedAppPackages: Set<String>,
    installedApps: List<InstalledAppEntry>,
    quota: QuotaSnapshot?,
    scheduledItems: List<ScheduledEpisodeItem>,
    collections: List<MediaCollectionEntity>,
    allEpisodes: List<MediaEpisodeEntity>,
    onOpenTodayPlan: () -> Unit,
    onOpenLibrary: () -> Unit,
    onStartAudioOffNow: () -> Unit,
    onLaunchInstalledApp: (entry: InstalledAppEntry, isParentTempUnlock: Boolean) -> Unit,
    onRequestParentAccess: () -> Unit
) {
    val firstDockFocus = remember { FocusRequester() }
    var now by remember { mutableStateOf(LocalDateTime.now()) }

    var lockedAppPrompt by remember { mutableStateOf<InstalledAppEntry?>(null) }
    var pinUnlockForApp by remember { mutableStateOf<InstalledAppEntry?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000L)
        }
    }

    val windowStatus = remember(appTimeWindows, now) {
        AppSchedulePolicy.evaluateNow(appTimeWindows, now)
    }

    val visibleApps = remember(installedApps, hiddenAppPackages) {
        installedApps.filter { it.packageName !in hiddenAppPackages }
    }
    val pinnedDockApps = remember(visibleApps) { visibleApps.take(2) }
    val moreApps = remember(visibleApps) { visibleApps.drop(2) }
    val listState = rememberLazyListState()
    val isScrolledDown by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 50
        }
    }
    val scrollScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolledDown) 0.72f else 0f,
        label = "home_scroll_scrim"
    )

    LaunchedEffect(Unit) {
        delay(80L)
        runCatching { firstDockFocus.requestFocus() }
    }

    fun handleAppClick(app: InstalledAppEntry) {
        val allowed = AppSchedulePolicy.canLaunchApp(
            packageName = app.packageName,
            windows = appTimeWindows,
            alwaysBlockedPackages = alwaysBlockedAppPackages,
            temporarilyAllowedPackage = null,
            now = now
        )
        if (allowed) {
            onLaunchInstalledApp(app, false)
        } else {
            lockedAppPrompt = app
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Full-bleed Bing Daily / Atmospheric Mesh Wallpaper
        EyeCareWallpaperBackdrop(
            wallpaperId = wallpaperId,
            wallpaperFiles = wallpaperFiles
        )

        // Smooth dark smoked scrim when scrolled down into the app grid so text & tiles stay crisp
        if (scrollScrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF070B12).copy(alpha = scrollScrimAlpha))
            )
        }

        // 2. Clean Vertical Scroll Canvas
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            // HERO VIEWPORT: Top minimal bar + Clock + Bottom Floating Frosted Glass Dock
            item(key = "hero_viewport") {
                val timeStr = remember(now) { now.format(DateTimeFormatter.ofPattern("HH:mm")) }
                val dateStr = remember(now) {
                    "${now.monthValue}月${now.dayOfMonth}日  ${AppSchedulePolicy.chineseDayOfWeek(now.dayOfWeek)}"
                }
                val remMinText = quota?.let { DateUtils.formatDurationMinutes(it.remainingSeconds) } ?: "--"
                val subtitleLine = buildString {
                    if (homeMode == HomeMode.PLAN && scheduledItems.isNotEmpty()) {
                        append("今日启蒙 ${scheduledItems.size} 集")
                    } else {
                        append("启蒙片库 ${collections.size} 个合集")
                    }
                    append("  ·  剩余观影 $remMinText")
                    append(if (windowStatus.isOpenNow) "  ·  ${windowStatus.summaryText}" else "  ·  仅看启蒙视频")
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(656.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Upper Zone: Top-left Apple TV clock & Top-right minimal translucent Wi-Fi + Lock icons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, start = 8.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(
                                text = dateStr,
                                style = TextStyle(
                                    color = Color(0xE8F8FAFC),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Medium,
                                    shadow = Shadow(Color(0x88000000), Offset(0f, 2f), 8f)
                                )
                            )
                            Text(
                                text = timeStr,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = 86.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-1.5).sp,
                                    shadow = Shadow(Color(0x99000000), Offset(0f, 4f), 14f)
                                )
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = subtitleLine,
                                style = TextStyle(
                                    color = Color(0xDDE2E8F0),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    shadow = Shadow(Color(0x88000000), Offset(0f, 2f), 6f)
                                )
                            )
                        }

                        // Minimal top-right Wi-Fi status + Parent Lock icon button
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            MinimalWifiIndicator()
                            MinimalParentLockButton(onClick = onRequestParentAccess)
                        }
                    }

                    // Bottom Zone: Sleek Floating Frosted Glass Dock (5 equal 16:9 deep smoked Morandi tiles)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(Color(0x42FFFFFF), Color(0x14FFFFFF))
                            )
                        ),
                        shadowElevation = 18.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x6E0B111C), Color(0x96070B12))
                                    )
                                )
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Slot 1: 今日启蒙 (Deep Warm Taupe)
                                AerialTileSlot(
                                    caption = null,
                                    modifier = Modifier.weight(1f),
                                    focusRequester = firstDockFocus,
                                    onClick = onOpenTodayPlan
                                ) { isFocused ->
                                    CoreMorandiTileArtwork(
                                        topColor = Color(0xE6645448),
                                        bottomColor = Color(0xEB473B32),
                                        title = "今日启蒙",
                                        glyph = CoreTileGlyph.TODAY_PLAN,
                                        badgeText = if (scheduledItems.isNotEmpty()) "${scheduledItems.size}集" else null,
                                        isFocused = isFocused
                                    )
                                }

                                // Slot 2: 启蒙片库 (Deep Mist Slate)
                                AerialTileSlot(
                                    caption = null,
                                    modifier = Modifier.weight(1f),
                                    onClick = onOpenLibrary
                                ) { isFocused ->
                                    CoreMorandiTileArtwork(
                                        topColor = Color(0xE6435262),
                                        bottomColor = Color(0xEB2F3A46),
                                        title = "启蒙片库",
                                        glyph = CoreTileGlyph.LIBRARY,
                                        badgeText = if (collections.isNotEmpty()) "${collections.size}" else null,
                                        isFocused = isFocused
                                    )
                                }

                                // Slot 3: 关屏熏听 (Deep Pine-Sage)
                                AerialTileSlot(
                                    caption = null,
                                    modifier = Modifier.weight(1f),
                                    onClick = onStartAudioOffNow
                                ) { isFocused ->
                                    CoreMorandiTileArtwork(
                                        topColor = Color(0xE63D544F),
                                        bottomColor = Color(0xEB2A3B38),
                                        title = "关屏熏听",
                                        glyph = CoreTileGlyph.AUDIO_OFF,
                                        badgeText = null,
                                        isFocused = isFocused
                                    )
                                }

                                // Slot 4 & Slot 5: Top 2 Installed TV Apps (Full-bleed Morandi matte tiles)
                                for (slotIdx in 0 until 2) {
                                    val app = pinnedDockApps.getOrNull(slotIdx)
                                    if (app != null) {
                                        val isBlocked = app.packageName in alwaysBlockedAppPackages
                                        val isAllowed = !isBlocked && windowStatus.isOpenNow
                                        AerialTileSlot(
                                            caption = null,
                                            modifier = Modifier.weight(1f),
                                            onClick = { handleAppClick(app) }
                                        ) { isFocused ->
                                            AppMorandiTileArtwork(
                                                app = app,
                                                isAllowedNow = isAllowed,
                                                isAlwaysBlocked = isBlocked,
                                                isFocused = isFocused
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // BELOW THE FOLD: Clean 5-Column Grid of Remaining Visible TV Apps (no duplication with dock!)
            if (moreApps.isNotEmpty()) {
                item(key = "apps_grid_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "更多电视应用（${moreApps.size}）",
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                shadow = Shadow(Color(0x99000000), Offset(0f, 2f), 6f)
                            )
                        )
                        Text(
                            text = if (windowStatus.isOpenNow) {
                                windowStatus.summaryText
                            } else {
                                "${windowStatus.summaryText} · 家长可输密码临时放行"
                            },
                            color = if (windowStatus.isOpenNow) TongTingColors.SuccessGreen else Color(0xD9E2E8F0),
                            fontSize = 13.sp
                        )
                    }
                }

                val rows = moreApps.chunked(5)
                itemsIndexed(rows, key = { idx, _ -> "tv_app_row_$idx" }) { _, rowApps ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        rowApps.forEach { app ->
                            val isBlocked = app.packageName in alwaysBlockedAppPackages
                            val isAllowed = !isBlocked && windowStatus.isOpenNow
                            AerialTileSlot(
                                caption = null,
                                modifier = Modifier.weight(1f),
                                onClick = { handleAppClick(app) }
                            ) { isFocused ->
                                AppMorandiTileArtwork(
                                    app = app,
                                    isAllowedNow = isAllowed,
                                    isAlwaysBlocked = isBlocked,
                                    isFocused = isFocused
                                )
                            }
                        }
                        repeat(5 - rowApps.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            item(key = "bottom_space") {
                Spacer(Modifier.height(28.dp))
            }
        }

        // Friendly Modal when clicking a locked 3rd-party App
        val lockedApp = lockedAppPrompt
        if (lockedApp != null) {
            LockedAppModal(
                app = lockedApp,
                isAlwaysBlocked = lockedApp.packageName in alwaysBlockedAppPackages,
                statusHint = windowStatus.summaryText,
                onDismiss = { lockedAppPrompt = null },
                onRequestParentOverride = {
                    lockedAppPrompt = null
                    pinUnlockForApp = lockedApp
                }
            )
        }

        // Parent 4-direction blind PIN for temporary 1-time app unlock
        val targetApp = pinUnlockForApp
        if (targetApp != null) {
            DpadLockDialog(
                expectedPin = expectedPin,
                title = "家长临时放行「${targetApp.label}」",
                subtitle = "盲按 4 位方向键密码，本次放行将在电视休眠或返回后自动重新上锁",
                onUnlocked = {
                    pinUnlockForApp = null
                    onLaunchInstalledApp(targetApp, true)
                },
                onDismiss = { pinUnlockForApp = null }
            )
        }
    }
}

/**
 * Strictly uniform 16:9 Apple TV / Aerial tile slot with optional external caption below.
 */
@Composable
fun AerialTileSlot(
    caption: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    artwork: @Composable (isFocused: Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1f,
        label = "aerial_tile_scale"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
        Surface(
            modifier = focusMod
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .scale(scale)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp &&
                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                    ) {
                        onClick()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .focusable(interactionSource = interactionSource),
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = if (isFocused) {
                BorderStroke(2.2.dp, Color(0xF5FFFFFF))
            } else {
                BorderStroke(0.8.dp, Color(0x2EFFFFFF))
            },
            shadowElevation = if (isFocused) 18.dp else 6.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
            ) {
                artwork(isFocused)
            }
        }

        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = caption,
                style = TextStyle(
                    color = if (isFocused) Color.White else Color(0xCCE2E8F0),
                    fontSize = 13.sp,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    shadow = Shadow(Color(0x99000000), Offset(0f, 1.5f), 4f)
                ),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun CoreMorandiTileArtwork(
    topColor: Color,
    bottomColor: Color,
    title: String,
    glyph: CoreTileGlyph,
    badgeText: String?,
    isFocused: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(topColor, bottomColor),
                    start = Offset(0f, 0f),
                    end = Offset(420f, 260f)
                )
            )
    ) {
        // Subtle matte top sheen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isFocused) 0.14f else 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(34.dp)) {
                val w = size.width
                val h = size.height
                val iconColor = Color(0xF2FFFFFF)
                when (glyph) {
                    CoreTileGlyph.TODAY_PLAN -> {
                        val p = Path().apply {
                            moveTo(w * 0.24f, h * 0.14f)
                            lineTo(w * 0.86f, h * 0.50f)
                            lineTo(w * 0.24f, h * 0.86f)
                            close()
                        }
                        drawPath(p, color = iconColor)
                    }
                    CoreTileGlyph.LIBRARY -> {
                        val gap = w * 0.13f
                        val cell = (w - gap * 3f) / 2f
                        listOf(
                            Offset(gap, gap),
                            Offset(gap * 2 + cell, gap),
                            Offset(gap, gap * 2 + cell),
                            Offset(gap * 2 + cell, gap * 2 + cell)
                        ).forEach { pos ->
                            drawRoundRect(
                                color = iconColor,
                                topLeft = pos,
                                size = Size(cell, cell),
                                cornerRadius = CornerRadius(cell * 0.28f, cell * 0.28f)
                            )
                        }
                    }
                    CoreTileGlyph.AUDIO_OFF -> {
                        val sw = w * 0.10f
                        drawArc(
                            color = iconColor,
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(w * 0.16f, h * 0.16f),
                            size = Size(w * 0.68f, h * 0.68f),
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(w * 0.10f, h * 0.48f),
                            size = Size(w * 0.20f, h * 0.36f),
                            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                        )
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(w * 0.70f, h * 0.48f),
                            size = Size(w * 0.20f, h * 0.36f),
                            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                        )
                    }
                }
            }

            Text(
                text = title,
                color = Color(0xF2F8FAFC),
                fontSize = 14.sp,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!badgeText.isNullOrBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color(0x38000000)
            ) {
                Text(
                    text = badgeText,
                    color = Color(0xE0F8FAFC),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun AppMorandiTileArtwork(
    app: InstalledAppEntry,
    isAllowedNow: Boolean,
    isAlwaysBlocked: Boolean,
    isFocused: Boolean
) {
    val topColor = Color(app.morandiTopColor).copy(alpha = 0.88f)
    val bottomColor = Color(app.morandiBottomColor).copy(alpha = 0.92f)
    val softIconFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.58f) })
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(topColor, bottomColor),
                    start = Offset(0f, 0f),
                    end = Offset(420f, 260f)
                )
            )
    ) {
        // Subtle matte top highlight
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isFocused) 0.12f else 0.05f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Centered softened icon + clean integrated Chinese label
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val bmp = app.iconBitmap
            if (bmp != null) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = Color(0x18FFFFFF),
                    shadowElevation = if (isFocused) 6.dp else 2.dp
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        colorFilter = softIconFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Text(
                text = app.label,
                color = Color(0xF0F8FAFC),
                fontSize = 13.sp,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Minimalist frosted lock badge in top-right when app is outside open window
        if (!isAllowedNow) {
            MinimalTileLockBadge(
                isAlwaysBlocked = isAlwaysBlocked,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            )
        }
    }
}

@Composable
private fun MinimalTileLockBadge(
    isAlwaysBlocked: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(22.dp),
        shape = CircleShape,
        color = Color(0x4D080E1A),
        border = BorderStroke(0.6.dp, Color(0x30FFFFFF))
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.size(11.dp)) {
                val w = size.width
                val h = size.height
                val tint = if (isAlwaysBlocked) Color(0xFFFCA5A5) else Color(0xE6F8FAFC)
                drawPadlock(w, h, tint)
            }
        }
    }
}

@Composable
private fun MinimalWifiIndicator() {
    Surface(
        modifier = Modifier.size(38.dp),
        shape = CircleShape,
        color = Color(0x330F172A),
        border = BorderStroke(0.8.dp, Color(0x2EFFFFFF))
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.size(18.dp)) {
                val w = size.width
                val h = size.height
                val tint = Color(0xE0F8FAFC)
                val sw = w * 0.11f
                drawArc(
                    color = tint,
                    startAngle = 225f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.08f, h * 0.18f),
                    size = Size(w * 0.84f, h * 0.84f),
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                drawArc(
                    color = tint,
                    startAngle = 225f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.36f),
                    size = Size(w * 0.52f, h * 0.52f),
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.09f,
                    center = Offset(w * 0.5f, h * 0.78f)
                )
            }
        }
    }
}

@Composable
private fun MinimalParentLockButton(
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.12f else 1f, label = "parent_lock_scale")
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = Modifier
            .size(38.dp)
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .focusable(interactionSource = interactionSource),
        shape = CircleShape,
        color = if (isFocused) Color(0xF0FFFFFF) else Color(0x330F172A),
        border = BorderStroke(if (isFocused) 1.5.dp else 0.8.dp, if (isFocused) Color.White else Color(0x38FFFFFF))
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val tint = if (isFocused) Color(0xFF0F172A) else Color(0xE8F8FAFC)
                drawPadlock(size.width, size.height, tint)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPadlock(w: Float, h: Float, tint: Color) {
    val sw = w * 0.13f
    drawArc(
        color = tint,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.26f, h * 0.12f),
        size = Size(w * 0.48f, h * 0.44f),
        style = Stroke(width = sw, cap = StrokeCap.Round)
    )
    drawLine(
        color = tint,
        start = Offset(w * 0.26f, h * 0.34f),
        end = Offset(w * 0.26f, h * 0.48f),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
    drawLine(
        color = tint,
        start = Offset(w * 0.74f, h * 0.34f),
        end = Offset(w * 0.74f, h * 0.48f),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.16f, h * 0.46f),
        size = Size(w * 0.68f, h * 0.44f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
    )
}

@Composable
private fun LockedAppModal(
    app: InstalledAppEntry,
    isAlwaysBlocked: Boolean,
    statusHint: String,
    onDismiss: () -> Unit,
    onRequestParentOverride: () -> Unit
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { backFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC060A12)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 460.dp, max = 580.dp),
            shape = RoundedCornerShape(24.dp),
            color = TongTingColors.Surface,
            border = BorderStroke(1.5.dp, Color(0x55FFFFFF)),
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isAlwaysBlocked) "「${app.label}」已被家长禁用" else "当前未到应用开放时间",
                    color = TongTingColors.WarmAmber,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (isAlwaysBlocked) {
                        "该应用已加入家长禁止列表，默认只能观看配置好的启蒙视频。"
                    } else {
                        "「${app.label}」当前处于护眼锁定状态，默认仅可播放配置好的启蒙视频。\n$statusHint"
                    },
                    color = TongTingColors.TextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 24.sp
                )
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvActionButton(
                        text = "返回看启蒙视频",
                        accent = true,
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(backFocus)
                    )
                    TvActionButton(
                        text = "家长密码临时放行",
                        onClick = onRequestParentOverride
                    )
                }
            }
        }
    }
}
