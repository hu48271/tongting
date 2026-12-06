package com.tongting.tv.ui.parent

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.db.DailySummaryRow
import com.tongting.tv.data.db.EpisodeStatRow
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.ui.theme.TongTingColors

@Composable
fun ReportTabContent(
    quota: QuotaSnapshot?,
    summaries: List<DailySummaryRow>,
    episodeStats: List<EpisodeStatRow>
) {
    val summaryMap = summaries.associateBy { it.dateKey }
    val last7Days = (6 downTo 0).map { ago ->
        val key = DateUtils.daysAgoKey(ago.toLong())
        summaryMap[key] ?: DailySummaryRow(key, 0, 0, 0)
    }
    val totalWatch7d = last7Days.sumOf { it.watchSeconds }
    val totalListen7d = last7Days.sumOf { it.listenSeconds }
    val maxDaySec = last7Days.maxOfOrNull { maxOf(it.watchSeconds, it.listenSeconds) }?.coerceAtLeast(60) ?: 60

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left column: Summary cards + 7-day bar chart
        Column(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MetricBox(
                    title = "今日看屏",
                    value = DateUtils.formatDurationMinutes(quota?.watchSecondsUsed ?: 0),
                    color = TongTingColors.WarmAmber,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "今日纯听熏听",
                    value = DateUtils.formatDurationMinutes(quota?.listenSecondsUsed ?: 0),
                    color = TongTingColors.AudioTeal,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "近7天总磨耳朵",
                    value = DateUtils.formatDurationMinutes(totalWatch7d + totalListen7d),
                    color = TongTingColors.SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(18.dp))

            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = TongTingColors.Surface
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "近 7 天学习趋势（看屏 vs 关屏熏听）",
                            color = TongTingColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("■ 看屏", color = TongTingColors.WarmAmber, fontSize = 13.sp)
                            Text("■ 熏听", color = TongTingColors.AudioTeal, fontSize = 13.sp)
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        for (row in last7Days) {
                            val watchFrac = (row.watchSeconds.toFloat() / maxDaySec).coerceIn(0f, 1f)
                            val listenFrac = (row.listenSeconds.toFloat() / maxDaySec).coerceIn(0f, 1f)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Text(
                                    text = "${(row.watchSeconds + row.listenSeconds) / 60}m",
                                    color = TongTingColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .fillMaxHeight(watchFrac.coerceAtLeast(0.03f))
                                            .background(TongTingColors.WarmAmber, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .fillMaxHeight(listenFrac.coerceAtLeast(0.03f))
                                            .background(TongTingColors.AudioTeal, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = row.dateKey.takeLast(5),
                                    color = TongTingColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right column: Episode repeat leaderboard
        Surface(
            modifier = Modifier.weight(0.9f).fillMaxHeight(),
            shape = RoundedCornerShape(18.dp),
            color = TongTingColors.Surface
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "每集刷遍数明细（自动累计）",
                    color = TongTingColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                if (episodeStats.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "暂无播放记录，开始看片或熏听后这里会自动统计",
                            color = TongTingColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(episodeStats, key = { it.episodeId }) { stat ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = TongTingColors.Background
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stat.episodeTitle,
                                            color = TongTingColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${stat.collectionTitle} · 第${stat.episodeIndex}集",
                                            color = TongTingColors.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "看 ${stat.watchCount} 遍 · 听 ${stat.listenCount} 遍",
                                            color = TongTingColors.WarmAmber,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "共 ${DateUtils.formatDurationMinutes(stat.watchSecondsTotal + stat.listenSecondsTotal)}",
                                            color = TongTingColors.AudioTeal,
                                            fontSize = 12.sp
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
}

@Composable
private fun MetricBox(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = TongTingColors.Surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, color = TongTingColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Text(text = value, color = color, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
