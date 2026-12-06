package com.tongting.tv.ui.lock

import android.view.SoundEffectConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.domain.DpadPinValidator
import com.tongting.tv.ui.theme.TongTingColors
import kotlinx.coroutines.delay

/**
 * Blind 4-direction D-pad PIN unlock overlay.
 * Displays only anonymous filled dots so children watching the screen cannot learn the direction combo.
 */
@Composable
fun DpadLockDialog(
    expectedPin: List<DpadDirection>,
    title: String = "家长密码验证",
    subtitle: String = "请使用遥控器【上 / 下 / 左 / 右】方向键盲按 4 位密码",
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val validator = remember(expectedPin) { DpadPinValidator(expectedPin) }

    var enteredCount by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("按返回键取消（界面不显示方向，防娃偷看）") }
    var isError by remember { mutableStateOf(false) }
    var cooldownSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(cooldownSec) {
        if (cooldownSec > 0) {
            delay(1000L)
            cooldownSec = validator.remainingCooldownSeconds()
            if (cooldownSec == 0) {
                isError = false
                statusText = "请重新输入 4 位方向键密码"
            } else {
                statusText = "连续输错次数过多，请等待 ${cooldownSec} 秒后再试"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9070B14))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val dir = when (event.key) {
                    Key.DirectionUp -> DpadDirection.UP
                    Key.DirectionDown -> DpadDirection.DOWN
                    Key.DirectionLeft -> DpadDirection.LEFT
                    Key.DirectionRight -> DpadDirection.RIGHT
                    Key.Back, Key.Escape -> {
                        onDismiss()
                        return@onPreviewKeyEvent true
                    }
                    else -> null
                } ?: return@onPreviewKeyEvent true

                view.playSoundEffect(SoundEffectConstants.CLICK)
                when (val res = validator.onDirection(dir)) {
                    is DpadPinValidator.InputResult.Progress -> {
                        enteredCount = res.enteredCount
                        isError = false
                        statusText = "已盲按 ${res.enteredCount} / 4 位"
                    }
                    is DpadPinValidator.InputResult.Unlocked -> {
                        enteredCount = 4
                        isError = false
                        onUnlocked()
                    }
                    is DpadPinValidator.InputResult.WrongPin -> {
                        enteredCount = 0
                        isError = true
                        statusText = "密码不对，还可以再试 ${res.remainingAttempts} 次"
                    }
                    is DpadPinValidator.InputResult.Cooldown -> {
                        enteredCount = 0
                        isError = true
                        cooldownSec = res.remainingSeconds
                        statusText = "连续输错次数过多，请等待 ${res.remainingSeconds} 秒后再试"
                    }
                }
                true
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 460.dp, max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = TongTingColors.Surface,
            border = androidx.compose.foundation.BorderStroke(2.dp, TongTingColors.WarmAmber.copy(alpha = 0.7f)),
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 36.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "🔑 $title",
                    color = TongTingColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = subtitle,
                    color = TongTingColors.TextSecondary,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(28.dp))

                // 4 anonymous blind dots
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    for (idx in 0 until 4) {
                        val filled = idx < enteredCount
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(
                                    color = if (filled) TongTingColors.WarmAmber else Color.Transparent,
                                    shape = CircleShape
                                )
                                .border(
                                    width = 2.5.dp,
                                    color = if (filled) TongTingColors.WarmAmber else TongTingColors.TextSecondary,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text(
                    text = statusText,
                    color = if (isError) TongTingColors.DangerRed else TongTingColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/**
 * Dialog for parents to record a new 4-direction D-pad PIN.
 */
@Composable
fun DpadPinSetupDialog(
    onPinSaved: (List<DpadDirection>) -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    var firstAttempt by remember { mutableStateOf<List<DpadDirection>?>(null) }
    var buffer by remember { mutableStateOf<List<DpadDirection>>(emptyList()) }
    var hint by remember { mutableStateOf("请按遥控器【上 / 下 / 左 / 右】设置 4 位新密码") }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9070B14))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val dir = when (event.key) {
                    Key.DirectionUp -> DpadDirection.UP
                    Key.DirectionDown -> DpadDirection.DOWN
                    Key.DirectionLeft -> DpadDirection.LEFT
                    Key.DirectionRight -> DpadDirection.RIGHT
                    Key.Back, Key.Escape -> {
                        onDismiss()
                        return@onPreviewKeyEvent true
                    }
                    else -> null
                } ?: return@onPreviewKeyEvent true

                view.playSoundEffect(SoundEffectConstants.CLICK)
                val next = buffer + dir
                if (next.size < 4) {
                    buffer = next
                    isError = false
                } else {
                    if (firstAttempt == null) {
                        firstAttempt = next
                        buffer = emptyList()
                        isError = false
                        hint = "请再按一遍确认新密码（${next.joinToString(" → ") { it.label }}）"
                    } else if (firstAttempt == next) {
                        onPinSaved(next)
                    } else {
                        firstAttempt = null
                        buffer = emptyList()
                        isError = true
                        hint = "两次输入不一致，请重新设置 4 位方向键密码"
                    }
                }
                true
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 460.dp, max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = TongTingColors.Surface,
            border = androidx.compose.foundation.BorderStroke(2.dp, TongTingColors.AudioTeal),
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 36.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "🔐 修改方向键四位密码",
                    color = TongTingColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = hint,
                    color = if (isError) TongTingColors.DangerRed else TongTingColors.TextSecondary,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    for (i in 0 until 4) {
                        val d = buffer.getOrNull(i)
                        Surface(
                            modifier = Modifier.size(54.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (d != null) TongTingColors.AudioTealSoft else TongTingColors.Background,
                            border = androidx.compose.foundation.BorderStroke(
                                2.dp,
                                if (d != null) TongTingColors.AudioTeal else TongTingColors.Divider
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = d?.label ?: "·",
                                    color = TongTingColors.TextPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "按返回键取消修改",
                    color = TongTingColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}
