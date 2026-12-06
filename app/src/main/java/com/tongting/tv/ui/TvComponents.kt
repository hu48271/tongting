package com.tongting.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tongting.tv.ui.theme.TongTingColors

@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = TongTingColors.Surface,
    focusedContainerColor: Color = TongTingColors.SurfaceElevated,
    borderColor: Color = TongTingColors.Divider,
    focusedBorderColor: Color = TongTingColors.WarmAmber,
    focusScale: Float = 1.04f,
    content: @Composable (isFocused: Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) focusScale else 1f,
        label = "tv_focus_scale"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (enabled && event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .focusable(enabled = enabled, interactionSource = interactionSource),
        shape = shape,
        color = if (isFocused && enabled) focusedContainerColor else containerColor,
        border = BorderStroke(
            width = if (isFocused && enabled) 3.dp else 1.dp,
            color = if (isFocused && enabled) focusedBorderColor else borderColor
        ),
        shadowElevation = if (isFocused && enabled) 12.dp else 2.dp
    ) {
        content(isFocused)
    }
}

@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    teal: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    fontSize: TextUnit = 16.sp,
    padding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    leading: (@Composable RowScope.() -> Unit)? = null
) {
    val bg = when {
        danger -> Color(0xFF451A1A)
        teal -> TongTingColors.AudioTealSoft
        accent -> TongTingColors.WarmAmberSoft
        else -> TongTingColors.Surface
    }
    val focusedBg = when {
        danger -> Color(0xFF991B1B)
        teal -> TongTingColors.AudioTeal
        accent -> TongTingColors.WarmAmber
        else -> TongTingColors.SurfaceElevated
    }
    val border = when {
        danger -> TongTingColors.DangerRed
        teal -> TongTingColors.AudioTeal
        accent -> TongTingColors.WarmAmber
        else -> TongTingColors.Divider
    }

    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        containerColor = bg,
        focusedContainerColor = focusedBg,
        borderColor = border.copy(alpha = 0.6f),
        focusedBorderColor = Color.White,
        focusScale = 1.05f
    ) { isFocused ->
        val contentColor = when {
            isFocused && (accent || teal) -> Color(0xFF0B111C)
            else -> TongTingColors.TextPrimary
        }
        Row(
            modifier = Modifier.padding(padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leading != null) leading()
            Text(
                text = text,
                color = contentColor,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 10.dp
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = backgroundColor
    ) {
        Box(modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 4.dp)) {
            Text(
                text = text,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
