package com.tongting.tv.ui.home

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.prefs.SourceFilter
import com.tongting.tv.domain.apps.TileColorExtractor
import com.tongting.tv.domain.wallpaper.WallpaperFiles
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.theme.TongTingColors
import java.io.File

/**
 * Dedicated clean Video Library screen so importing 10 or 100 Quark/Local collections
 * never crowds the Home dock or pushes TV apps out of reach.
 */
@Composable
fun LibraryScreen(
    wallpaperId: String,
    wallpaperFiles: WallpaperFiles,
    sourceFilter: SourceFilter,
    collections: List<MediaCollectionEntity>,
    onSelectSourceFilter: (SourceFilter) -> Unit,
    onOpenCollection: (MediaCollectionEntity) -> Unit,
    onBack: () -> Unit,
    onRequestParentAccess: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val hasQuark = remember(collections) { collections.any { it.sourceType == MediaCollectionEntity.SOURCE_QUARK } }
    val hasLocal = remember(collections) { collections.any { it.sourceType == MediaCollectionEntity.SOURCE_LOCAL } }
    val filtered = remember(collections, sourceFilter) {
        when (sourceFilter) {
            SourceFilter.QUARK -> collections.filter { it.sourceType == MediaCollectionEntity.SOURCE_QUARK }
            SourceFilter.LOCAL -> collections.filter { it.sourceType == MediaCollectionEntity.SOURCE_LOCAL }
            SourceFilter.ALL -> collections
        }
    }

    LaunchedEffect(filtered.size, sourceFilter) {
        runCatching { firstFocus.requestFocus() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        EyeCareWallpaperBackdrop(wallpaperId = wallpaperId, wallpaperFiles = wallpaperFiles)
        Box(modifier = Modifier.fillMaxSize().background(Color(0x99080E1A)))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 44.dp, vertical = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TvActionButton(text = "← 返回桌面", onClick = onBack)
                    Column {
                        Text(
                            text = "启蒙片库（共 ${filtered.size} 个合集）",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "支持夸克网盘会员在线播放与本地/U盘资源，点击合集即可选集",
                            color = Color(0xCCCBD5E1),
                            fontSize = 14.sp
                        )
                    }
                }

                if (hasQuark && hasLocal) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SourceFilter.entries.forEach { f ->
                            TvActionButton(
                                text = f.label,
                                accent = sourceFilter == f,
                                fontSize = 14.sp,
                                padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                onClick = { onSelectSourceFilter(f) }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(24.dp), color = Color(0xCC131C2E)) {
                        Column(
                            modifier = Modifier.padding(horizontal = 44.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("当前片库暂无启蒙合集", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "进入家长后台或打开手机管理页，登录夸克网盘导入动画文件夹，或扫描本地/U盘目录。",
                                color = TongTingColors.TextSecondary,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(22.dp))
                            TvActionButton(
                                text = "🔑 进入家长后台导入",
                                accent = true,
                                modifier = Modifier.focusRequester(firstFocus),
                                onClick = onRequestParentAccess
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    contentPadding = PaddingValues(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(filtered, key = { _, col -> col.id }) { idx, col ->
                        val isQuark = col.sourceType == MediaCollectionEntity.SOURCE_QUARK
                        val (topC, botC) = remember(col.id) { TileColorExtractor.fallbackFor(col.title) }

                        AerialTileSlot(
                            caption = col.title,
                            focusRequester = if (idx == 0) firstFocus else null,
                            onClick = { onOpenCollection(col) }
                        ) { _ ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                val cover = col.coverPath?.takeIf { File(it).exists() }
                                if (cover != null) {
                                    AsyncImage(
                                        model = File(cover),
                                        contentDescription = col.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(Color(topC), Color(botC))
                                                )
                                            )
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = col.title,
                                            color = Color(0xF2FFFFFF),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (isQuark) {
                                    StatusPill(
                                        text = "☁️ 夸克",
                                        backgroundColor = Color(0x990B1A30),
                                        textColor = Color(0xFF93C5FD),
                                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                    )
                                }
                                StatusPill(
                                    text = "${col.episodeCount} 集",
                                    backgroundColor = Color(0x99000000),
                                    textColor = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
