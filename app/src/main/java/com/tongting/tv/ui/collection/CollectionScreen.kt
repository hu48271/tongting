package com.tongting.tv.ui.collection

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.TvFocusableSurface
import com.tongting.tv.ui.theme.TongTingColors
import java.io.File

@Composable
fun CollectionScreen(
    collection: MediaCollectionEntity,
    episodes: List<MediaEpisodeEntity>,
    onBack: () -> Unit,
    onPlayQueue: (queue: List<MediaEpisodeEntity>, startIndex: Int, audioOff: Boolean) -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(episodes.size) {
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TongTingColors.Background)
            .padding(horizontal = 42.dp, vertical = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TvActionButton(text = "← 返回首页", onClick = onBack)
                Column {
                    Text(
                        text = collection.title,
                        color = TongTingColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "共 ${episodes.size} 集 · " +
                            if (collection.sourceType == MediaCollectionEntity.SOURCE_QUARK) "☁️ 夸克网盘在线选集" else "自由模式选集",
                        color = TongTingColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }

            if (episodes.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvActionButton(
                        text = "▶ 从头连播",
                        accent = true,
                        onClick = { onPlayQueue(episodes, 0, false) }
                    )
                    TvActionButton(
                        text = "🎧 关屏熏听本合集",
                        teal = true,
                        onClick = { onPlayQueue(episodes, 0, true) }
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(episodes, key = { _, ep -> ep.id }) { idx, ep ->
                TvFocusableSurface(
                    onClick = { onPlayQueue(episodes, idx, ep.isAudioOnly) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                                .background(Color(0xFF1E293B))
                        ) {
                            val thumb = ep.thumbnailPath?.takeIf { File(it).exists() }
                            if (thumb != null) {
                                AsyncImage(
                                    model = File(thumb),
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (ep.isAudioOnly) "🎧 第 ${ep.episodeIndex} 首" else "第 ${ep.episodeIndex} 集",
                                        color = TongTingColors.TextPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (ep.durationMs > 0L) {
                                StatusPill(
                                    text = DateUtils.formatMs(ep.durationMs),
                                    backgroundColor = Color(0xCC000000),
                                    textColor = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "${ep.episodeIndex}. ${ep.title}",
                                color = TongTingColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "看 ${ep.watchCount} 遍 · 听 ${ep.listenCount} 遍",
                                color = TongTingColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
