package com.tongting.tv.ui.lock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.theme.TongTingColors
import kotlinx.coroutines.delay

@Composable
fun TimeUpLockScreen(
    quota: QuotaSnapshot,
    expectedPin: List<DpadDirection>,
    canStartAudioOffToday: Boolean,
    onStartAudioOffToday: () -> Unit,
    onExtendMinutes: (minutes: Int, isElderQuick: Boolean) -> Unit,
    onOpenParentDashboard: () -> Unit
) {
    var showPinForExtend by remember { mutableStateOf(false) }
    var showPinForParent by remember { mutableStateOf(false) }
    var parentExtendUnlocked by remember { mutableStateOf(false) }
    var elderExtendUnlocked by remember { mutableStateOf(false) }

    var elderHoldActive by remember { mutableStateOf(false) }
    var elderHoldProgress by remember { mutableFloatStateOf(0f) }
    var elderFocused by remember { mutableStateOf(false) }
    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

    LaunchedEffect(elderHoldActive) {
        if (elderHoldActive) {
            val steps = 30
            for (i in 1..steps) {
                delay(100L)
                if (!elderHoldActive) break
                elderHoldProgress = i.toFloat() / steps
                if (i == steps) {
                    elderExtendUnlocked = true
                    elderHoldActive = false
                    elderHoldProgress = 0f
                }
            }
        } else {
            elderHoldProgress = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A101D), Color(0xFF141D30), Color(0xFF0A101D))
                )
            )
            .padding(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 820.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (quota.isInSleepWindow) "🌙 晚安休息时间" else "🌙 今日观影时间已到",
                color = TongTingColors.WarmAmber,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (quota.isInSleepWindow) {
                    "现在是宝宝护眼睡眠时段，明天再来和动画朋友见面吧"
                } else {
                    "小眼睛需要休息啦！今天已经看了 ${DateUtils.formatDurationMinutes(quota.watchSecondsUsed)}，" +
                        "纯听熏听 ${DateUtils.formatDurationMinutes(quota.listenSecondsUsed)}"
                },
                color = TongTingColors.TextSecondary,
                fontSize = 18.sp
            )

            Spacer(Modifier.height(32.dp))

            // If audio listening is allowed outside screen-time quota, let kids switch to pure black-screen audio!
            if (canStartAudioOffToday && !quota.countAudioInLimit && !quota.isInSleepWindow) {
                TvActionButton(
                    text = "🎧 切到关屏熏听（纯听不伤眼，不占看屏时长）",
                    onClick = onStartAudioOffToday,
                    teal = true,
                    fontSize = 18.sp,
                    modifier = Modifier.focusRequester(primaryFocus)
                )
                Spacer(Modifier.height(24.dp))
            }

            // Temporary extension controls (visible after PIN unlock OR elder 3s hold)
            if (parentExtendUnlocked || elderExtendUnlocked) {
                val isElder = elderExtendUnlocked && !parentExtendUnlocked
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TongTingColors.Surface,
                    border = BorderStroke(1.5.dp, TongTingColors.WarmAmber.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (isElder) {
                                "👴 老人临时加时（今日还可加 ${quota.elderRemainingMinutes} 分钟）"
                            } else {
                                "🔑 家长已解锁 · 请选择临时加时时长"
                            },
                            color = TongTingColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            TvActionButton(
                                text = "+5 分钟",
                                accent = true,
                                fontSize = 18.sp,
                                onClick = { onExtendMinutes(5, isElder) }
                            )
                            TvActionButton(
                                text = "+15 分钟",
                                accent = true,
                                fontSize = 18.sp,
                                onClick = { onExtendMinutes(15, isElder) }
                            )
                            TvActionButton(
                                text = "+30 分钟",
                                accent = true,
                                fontSize = 18.sp,
                                onClick = { onExtendMinutes(30, isElder) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvActionButton(
                    text = "🔑 方向键密码加时",
                    onClick = { showPinForExtend = true },
                    accent = !canStartAudioOffToday,
                    modifier = if (!canStartAudioOffToday || quota.countAudioInLimit || quota.isInSleepWindow) {
                        Modifier.focusRequester(primaryFocus)
                    } else {
                        Modifier
                    }
                )

                TvActionButton(
                    text = "⚙ 进入家长后台",
                    onClick = { showPinForParent = true }
                )

                if (quota.elderQuickExtendEnabled && quota.elderRemainingMinutes > 0 && !elderExtendUnlocked) {
                    Surface(
                        modifier = Modifier
                            .width(260.dp)
                            .onFocusChanged {
                                elderFocused = it.isFocused
                                if (!it.isFocused) elderHoldActive = false
                            }
                            .onPreviewKeyEvent { ev ->
                                val isOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                                if (!isOk) return@onPreviewKeyEvent false
                                if (ev.type == KeyEventType.KeyDown) {
                                    elderHoldActive = true
                                    true
                                } else if (ev.type == KeyEventType.KeyUp) {
                                    elderHoldActive = false
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusable(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (elderFocused) TongTingColors.SurfaceElevated else TongTingColors.Surface,
                        border = BorderStroke(
                            width = if (elderFocused) 3.dp else 1.dp,
                            color = if (elderFocused) TongTingColors.WarmAmber else TongTingColors.Divider
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "👴 老人长按【确认键】3秒加时",
                                color = TongTingColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (elderHoldProgress > 0f) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { elderHoldProgress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = TongTingColors.WarmAmber,
                                    trackColor = TongTingColors.Background
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showPinForExtend) {
            DpadLockDialog(
                expectedPin = expectedPin,
                title = "解锁临时加时",
                onUnlocked = {
                    showPinForExtend = false
                    parentExtendUnlocked = true
                },
                onDismiss = { showPinForExtend = false }
            )
        }

        if (showPinForParent) {
            DpadLockDialog(
                expectedPin = expectedPin,
                title = "进入家长后台",
                onUnlocked = {
                    showPinForParent = false
                    onOpenParentDashboard()
                },
                onDismiss = { showPinForParent = false }
            )
        }
    }
}
