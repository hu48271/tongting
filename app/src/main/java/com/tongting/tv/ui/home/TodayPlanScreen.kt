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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.ScheduledEpisodeItem
import com.tongting.tv.domain.ScheduledTag
import com.tongting.tv.domain.apps.TileColorExtractor
import com.tongting.tv.domain.wallpaper.WallpaperFiles
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.theme.TongTingColors
import java.io.File

/**
 * Dedicated clean screen for Today's Scheduled Enlightenment Plan.
 */
@Composable
fun TodayPlanScreen(
    wallpaperId: String,
    wallpaperFiles: WallpaperFiles,
    scheduledItems: List<ScheduledEpisodeItem>,
    onBack: () -> Unit,
    onPlayQueue: (queue: List<MediaEpisodeEntity>, startIndex: Int, audioOff: Boolean) -> Unit,
    onOpenLibrary: () -> Unit,
    onRequestParentAccess: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val queue = remember(scheduledItems) { scheduledItems.map { it.episode } }

    LaunchedEffect(scheduledItems.size) {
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
                            text = "今日启蒙课表（共 ${scheduledItems.size} 集）",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "只显示今天计划好的视频，按确认键立刻播放",
                            color = Color(0xCCCBD5E1),
                            fontSize = 14.sp
                        )
                    }
                }

                if (scheduledItems.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvActionButton(
                            text = "▶ 连播今日全部",
                            accent = true,
                            onClick = { onPlayQueue(queue, 0, false) }
                        )
                        TvActionButton(
                            text = "🎧 关屏熏听今日",
                            teal = true,
                            onClick = { onPlayQueue(queue, 0, true) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            if (scheduledItems.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xCC131C2E)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 44.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "还没有配置今天的启蒙计划",
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "你可以在手机管理页或家长后台为任意夸克/本地合集一键套用「庆爸 7 天循环」计划，\n也可以直接去「启蒙片库」自由选集观看。",
                                color = TongTingColors.TextSecondary,
                                fontSize = 15.sp,
                                lineHeight = 24.sp
                            )
                            Spacer(Modifier.height(22.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                TvActionButton(
                                    text = "📺 去启蒙片库选集",
                                    accent = true,
                                    modifier = Modifier.focusRequester(firstFocus),
                                    onClick = onOpenLibrary
                                )
                                TvActionButton(
                                    text = "🔑 进家长后台配计划",
                                    onClick = onRequestParentAccess
                                )
                            }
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
                    itemsIndexed(
                        scheduledItems,
                        key = { idx, it -> "${it.planId}_${it.episode.id}_$idx" }
                    ) { idx, item ->
                        val ep = item.episode
                        val (tagBg, tagFg) = when (item.tag) {
                            ScheduledTag.NEW -> TongTingColors.WarmAmberSoft to TongTingColors.WarmAmber
                            ScheduledTag.CYCLE -> Color(0xFF133824) to TongTingColors.SuccessGreen
                            ScheduledTag.REVIEW -> TongTingColors.ReviewIndigoSoft to TongTingColors.ReviewIndigo
                        }
                        val (topC, botC) = remember(ep.collectionId) {
                            TileColorExtractor.fallbackFor(item.collectionTitle)
                        }
                        AerialTileSlot(
                            caption = "${ep.title} · 看${ep.watchCount} 听${ep.listenCount}",
                            focusRequester = if (idx == 0) firstFocus else null,
                            onClick = { onPlayQueue(queue, idx, ep.isAudioOnly) }
                        ) { _ ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                val thumb = ep.thumbnailPath?.takeIf { File(it).exists() }
                                if (thumb != null) {
                                    AsyncImage(
                                        model = File(thumb),
                                        contentDescription = ep.title,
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
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "第 ${ep.episodeIndex} 集",
                                            color = Color(0xF2FFFFFF),
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                StatusPill(
                                    text = "${item.tag.label} · ${item.cycleLabel}",
                                    backgroundColor = tagBg.copy(alpha = 0.92f),
                                    textColor = tagFg,
                                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                )
                                if (ep.durationMs > 0L) {
                                    StatusPill(
                                        text = DateUtils.formatMs(ep.durationMs),
                                        backgroundColor = Color(0xB3000000),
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
}
