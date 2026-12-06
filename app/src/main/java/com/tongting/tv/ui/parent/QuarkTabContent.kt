package com.tongting.tv.ui.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.domain.quark.QuarkAuthService
import com.tongting.tv.domain.quark.QuarkDriveClient
import com.tongting.tv.domain.quark.QuarkFileItem
import com.tongting.tv.domain.quark.QuarkQrPollResult
import com.tongting.tv.domain.quark.QuarkQrSession
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.theme.TongTingColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class FolderCrumb(val fid: String, val name: String)

@Composable
fun QuarkTabContent(
    settings: ParentalSettings,
    quarkCollections: List<MediaCollectionEntity>,
    quarkAuthService: QuarkAuthService,
    quarkDriveClient: QuarkDriveClient,
    adminServerUrl: String?,
    onSelectQuality: (QuarkQuality) -> Unit,
    onToggleResumePlayback: (Boolean) -> Unit,
    onSyncAll: () -> Unit,
    onDeleteQuarkCollection: (String) -> Unit,
    onLogout: () -> Unit,
    onToast: (String) -> Unit
) {
    if (!settings.isQuarkLoggedIn) {
        QuarkQrLoginView(
            quarkAuthService = quarkAuthService,
            adminServerUrl = adminServerUrl,
            onLoggedIn = { msg -> onToast(msg) }
        )
    } else {
        QuarkLoggedInWorkspace(
            settings = settings,
            quarkCollections = quarkCollections,
            quarkDriveClient = quarkDriveClient,
            onSelectQuality = onSelectQuality,
            onToggleResumePlayback = onToggleResumePlayback,
            onSyncAll = onSyncAll,
            onDeleteQuarkCollection = onDeleteQuarkCollection,
            onLogout = onLogout,
            onToast = onToast
        )
    }
}

@Composable
private fun QuarkQrLoginView(
    quarkAuthService: QuarkAuthService,
    adminServerUrl: String?,
    onLoggedIn: (String) -> Unit
) {
    var session by remember { mutableStateOf<QuarkQrSession?>(null) }
    var statusText by remember { mutableStateOf("正在向夸克请求登录二维码...") }
    var isExpiredOrError by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        session = null
        isExpiredOrError = false
        statusText = "正在向夸克请求登录二维码..."
        quarkAuthService.createQrLoginSession()
            .onSuccess { created ->
                session = created
                statusText = "请打开手机【夸克 App】扫一扫，并在手机上点确认登录"
            }
            .onFailure { err ->
                isExpiredOrError = true
                statusText = err.message ?: "获取扫码二维码失败，可改用手机网页粘贴 Cookie 登录"
            }
    }

    // Poll QR scan status every 2.5 seconds while active
    LaunchedEffect(session) {
        val active = session ?: return@LaunchedEffect
        while (true) {
            delay(2500L)
            when (val res = quarkAuthService.pollQrStatus(active)) {
                QuarkQrPollResult.Waiting -> Unit
                QuarkQrPollResult.Expired -> {
                    isExpiredOrError = true
                    statusText = "二维码已过期，请点击下方【刷新二维码】"
                    break
                }
                is QuarkQrPollResult.Error -> {
                    statusText = res.message
                }
                is QuarkQrPollResult.Confirmed -> {
                    statusText = "扫码成功！正在换取夸克会员登录凭证..."
                    quarkAuthService.completeLoginWithTicket(res.serviceTicket)
                        .onSuccess { info ->
                            onLoggedIn("夸克网盘登录成功：${info.nickname}（${info.memberLabel}）")
                        }
                        .onFailure { err ->
                            isExpiredOrError = true
                            statusText = "换取登录凭证失败：${err.message}"
                        }
                    break
                }
            }
        }
    }

    val qrBitmap = remember(session?.qrContentUrl) {
        session?.qrContentUrl?.let { QrCodeHelper.generate(it, 420) }
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            modifier = Modifier.size(290.dp)
        ) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                when {
                    qrBitmap != null -> Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "夸克扫码登录二维码",
                        modifier = Modifier.fillMaxSize()
                    )
                    isExpiredOrError -> Text("二维码加载失败", color = Color.Black, fontSize = 16.sp)
                    else -> CircularProgressIndicator(color = TongTingColors.WarmAmber)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "☁️ 夸克网盘 · 扫码登录",
                color = TongTingColors.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = statusText,
                color = if (isExpiredOrError) TongTingColors.DangerRed else TongTingColors.WarmAmber,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "• 登录夸克会员账号后，可直接在电视上高速播放网盘里的英语动画与磨耳朵音频\n" +
                    "• 家长勾选指定动画文件夹导入为合集，绝不会把整个网盘隐私暴露给孩子\n" +
                    "• 如需使用 Cookie 兜底登录，或用手机更方便地勾选网盘目录，请打开：\n" +
                    "  ${adminServerUrl ?: "手机扫码管理页"} → 【☁️ 夸克】标签页",
                color = TongTingColors.TextSecondary,
                fontSize = 15.sp,
                lineHeight = 26.sp
            )
            Spacer(Modifier.height(6.dp))
            TvActionButton(
                text = "🔄 刷新扫码二维码",
                accent = true,
                onClick = { refreshKey += 1 }
            )
        }
    }
}

@Composable
private fun QuarkLoggedInWorkspace(
    settings: ParentalSettings,
    quarkCollections: List<MediaCollectionEntity>,
    quarkDriveClient: QuarkDriveClient,
    onSelectQuality: (QuarkQuality) -> Unit,
    onToggleResumePlayback: (Boolean) -> Unit,
    onSyncAll: () -> Unit,
    onDeleteQuarkCollection: (String) -> Unit,
    onLogout: () -> Unit,
    onToast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val breadcrumbs = remember { mutableStateListOf(FolderCrumb("0", "夸克根目录")) }
    val currentCrumb = breadcrumbs.last()

    var items by remember { mutableStateOf<List<QuarkFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun loadCurrentDir() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching { quarkDriveClient.listDirectory(currentCrumb.fid) }
                .onSuccess { items = it }
                .onFailure { loadError = it.message ?: "加载目录失败" }
            isLoading = false
        }
    }

    LaunchedEffect(currentCrumb.fid) {
        loadCurrentDir()
    }

    val currentPathDisplay = breadcrumbs.drop(1).joinToString("/", prefix = "/") { it.name }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        // Left: Cloud Directory Browser
        Column(modifier = Modifier.weight(1.25f).fillMaxHeight()) {
            Surface(shape = RoundedCornerShape(16.dp), color = TongTingColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📂 路径：$currentPathDisplay",
                            color = TongTingColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (breadcrumbs.size > 1) {
                                TvActionButton(
                                    text = "⬆ 上一级",
                                    fontSize = 13.sp,
                                    padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { breadcrumbs.removeAt(breadcrumbs.lastIndex) }
                                )
                            }
                            TvActionButton(
                                text = if (isImporting) "导入中..." else "+ 导入当前目录",
                                accent = true,
                                enabled = !isImporting,
                                fontSize = 13.sp,
                                padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = {
                                    scope.launch {
                                        isImporting = true
                                        runCatching {
                                            quarkDriveClient.importFolderAsCollection(
                                                currentCrumb.fid,
                                                currentCrumb.name,
                                                currentPathDisplay
                                            )
                                        }.onSuccess { onToast(it.summary) }
                                            .onFailure { onToast("导入失败：${it.message}") }
                                        isImporting = false
                                    }
                                }
                            )
                            TvActionButton(
                                text = "⚡ 批量导入子文件夹",
                                teal = true,
                                enabled = !isImporting,
                                fontSize = 13.sp,
                                padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = {
                                    scope.launch {
                                        isImporting = true
                                        onToast("正在批量扫描并导入子文件夹...")
                                        runCatching {
                                            quarkDriveClient.batchImportSubfolders(
                                                currentCrumb.fid,
                                                currentPathDisplay.trimEnd('/')
                                            )
                                        }.onSuccess { onToast(it.summary) }
                                            .onFailure { onToast("批量导入失败：${it.message}") }
                                        isImporting = false
                                    }
                                }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TongTingColors.WarmAmber)
                }
                loadError != null -> Surface(shape = RoundedCornerShape(14.dp), color = TongTingColors.Surface) {
                    Column(Modifier.padding(20.dp)) {
                        Text(loadError.orEmpty(), color = TongTingColors.DangerRed, fontSize = 15.sp)
                        Spacer(Modifier.height(10.dp))
                        TvActionButton(text = "重试", accent = true, onClick = { loadCurrentDir() })
                    }
                }
                items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("此目录下没有文件夹或音视频文件", color = TongTingColors.TextSecondary, fontSize = 15.sp)
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.fid }) { entry ->
                        if (entry.isDir) {
                            Surface(shape = RoundedCornerShape(12.dp), color = TongTingColors.Surface) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "📁 ${entry.name}",
                                        color = TongTingColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TvActionButton(
                                            text = "进入",
                                            fontSize = 13.sp,
                                            padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            onClick = { breadcrumbs.add(FolderCrumb(entry.fid, entry.name)) }
                                        )
                                        TvActionButton(
                                            text = "直接导入",
                                            accent = true,
                                            enabled = !isImporting,
                                            fontSize = 13.sp,
                                            padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            onClick = {
                                                scope.launch {
                                                    isImporting = true
                                                    val p = if (currentPathDisplay == "/") "/${entry.name}" else "$currentPathDisplay/${entry.name}"
                                                    runCatching {
                                                        quarkDriveClient.importFolderAsCollection(entry.fid, entry.name, p)
                                                    }.onSuccess { onToast(it.summary) }
                                                        .onFailure { onToast("导入失败：${it.message}") }
                                                    isImporting = false
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(shape = RoundedCornerShape(10.dp), color = TongTingColors.Background) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = (if (entry.isAudio) "🎧 " else "🎬 ") + entry.name,
                                        color = TongTingColors.TextSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val mb = entry.sizeBytes / (1024 * 1024)
                                    Text("${mb} MB", color = TongTingColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right: Account info, Quality defaults, Imported Cloud Collections
        Column(modifier = Modifier.weight(0.75f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), color = TongTingColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = settings.quarkNickname.ifBlank { "夸克账号" },
                                color = TongTingColors.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            StatusPill(
                                text = settings.quarkMemberLabel.ifBlank { "已登录" },
                                backgroundColor = TongTingColors.WarmAmberSoft,
                                textColor = TongTingColors.WarmAmber
                            )
                        }
                        TvActionButton(
                            text = "退出",
                            danger = true,
                            fontSize = 13.sp,
                            padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            onClick = onLogout
                        )
                    }

                    Text("默认画质（播放页也可随时切换）：", color = TongTingColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuarkQuality.entries.forEach { q ->
                            TvActionButton(
                                text = q.label.substringBefore(" "),
                                accent = settings.quarkPreferredQuality == q,
                                fontSize = 12.sp,
                                padding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                onClick = { onSelectQuality(q) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvActionButton(
                            text = "🔄 同步全部网盘合集",
                            teal = true,
                            fontSize = 13.sp,
                            padding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                            onClick = onSyncAll
                        )
                        TvActionButton(
                            text = if (settings.resumePlaybackEnabled) "⏩ 断点续播：开" else "⏩ 断点续播：关",
                            fontSize = 13.sp,
                            padding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                            onClick = { onToggleResumePlayback(!settings.resumePlaybackEnabled) }
                        )
                    }
                }
            }

            Text(
                text = "已导入的夸克合集（${quarkCollections.size}）",
                color = TongTingColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(quarkCollections, key = { it.id }) { col ->
                    Surface(shape = RoundedCornerShape(12.dp), color = TongTingColors.Surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(col.title, color = TongTingColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${col.episodeCount} 集 · 可直接建计划", color = TongTingColors.TextSecondary, fontSize = 12.sp)
                            }
                            TvActionButton(
                                text = "移除",
                                danger = true,
                                fontSize = 12.sp,
                                padding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                onClick = { onDeleteQuarkCollection(col.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
