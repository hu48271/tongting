package com.tongting.tv.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tongting.tv.domain.wallpaper.WallpaperFiles

data class EyeCareWallpaper(
    val id: String,
    val name: String,
    val isPhoto: Boolean = false,
    val baseColor: Color = Color(0xFF0A1322),
    val glowA: Color = Color(0xFF1D4ED8),
    val glowB: Color = Color(0xFF0D9488),
    val glowC: Color = Color(0xFF312E81)
)

object EyeCareWallpapers {
    const val BING_DAILY_ID = "bing_daily"
    const val CUSTOM_PHOTO_ID = "custom_photo"

    val all: List<EyeCareWallpaper> = listOf(
        EyeCareWallpaper(
            id = BING_DAILY_ID,
            name = "必应每日精选",
            isPhoto = true,
            baseColor = Color(0xFF0A1628),
            glowA = Color(0xFF1E3A5F),
            glowB = Color(0xFF0F4C5C),
            glowC = Color(0xFF1E1B4B)
        ),
        EyeCareWallpaper(
            id = "mesh_aurora",
            name = "深海极光",
            baseColor = Color(0xFF07111F),
            glowA = Color(0xFF0EA5E9),
            glowB = Color(0xFF14B8A6),
            glowC = Color(0xFF3730A3)
        ),
        EyeCareWallpaper(
            id = "mesh_twilight",
            name = "静谧暮色",
            baseColor = Color(0xFF0D1020),
            glowA = Color(0xFF4F46E5),
            glowB = Color(0xFF9333EA),
            glowC = Color(0xFF1D4ED8)
        ),
        EyeCareWallpaper(
            id = "mesh_dawn",
            name = "暖雾晨光",
            baseColor = Color(0xFF141118),
            glowA = Color(0xFFD97706),
            glowB = Color(0xFFBE185D),
            glowC = Color(0xFF3B2F63)
        ),
        EyeCareWallpaper(
            id = "mesh_pine",
            name = "松林夜色",
            baseColor = Color(0xFF071413),
            glowA = Color(0xFF059669),
            glowB = Color(0xFF0F766E),
            glowC = Color(0xFF1E3A5F)
        ),
        EyeCareWallpaper(
            id = "mesh_cosmos",
            name = "深空星幕",
            baseColor = Color(0xFF060A14),
            glowA = Color(0xFF2563EB),
            glowB = Color(0xFF0284C7),
            glowC = Color(0xFF4338CA)
        )
    )

    fun byId(id: String?): EyeCareWallpaper {
        if (id == CUSTOM_PHOTO_ID) {
            return EyeCareWallpaper(id = CUSTOM_PHOTO_ID, name = "自定义照片", isPhoto = true)
        }
        return all.firstOrNull { it.id == id } ?: all.first()
    }
}

/**
 * Full-bleed Aerial-style wallpaper backdrop:
 * - Renders high-res Bing Daily or custom scenic photography when selected and cached.
 * - Falls back smoothly to refined macOS/tvOS atmospheric mesh gradients (no cartoonish vector hills).
 * - Always applies a subtle cinematic scrim behind the top-left clock and bottom glass dock.
 */
@Composable
fun EyeCareWallpaperBackdrop(
    wallpaperId: String,
    wallpaperFiles: WallpaperFiles,
    modifier: Modifier = Modifier
) {
    val wp = EyeCareWallpapers.byId(wallpaperId)
    val photoFile = when (wallpaperId) {
        EyeCareWallpapers.BING_DAILY_ID -> wallpaperFiles.bingFile
        EyeCareWallpapers.CUSTOM_PHOTO_ID -> wallpaperFiles.customFile
        else -> null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Base atmospheric mesh gradient (always drawn underneath so zero flash during load)
        SmoothMeshGradientCanvas(wp)

        // 2. Photographic wallpaper when available
        if (photoFile != null && photoFile.exists()) {
            val ctx = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(ctx)
                    .data(photoFile)
                    .memoryCacheKey("${photoFile.name}_${wallpaperFiles.versionStamp}")
                    .crossfade(450)
                    .build(),
                contentDescription = wp.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 3. Cinematic protective vignette scrim so white clock & glass dock always read effortlessly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color(0x52060B14),
                        0.34f to Color(0x1E060B14),
                        0.66f to Color(0x28060B14),
                        1.00f to Color(0x88060B14)
                    )
                )
        )
    }
}

@Composable
private fun SmoothMeshGradientCanvas(wp: EyeCareWallpaper) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawRect(color = wp.baseColor)

        // Upper-right luminous atmospheric bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(wp.glowA.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(w * 0.78f, h * 0.22f),
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.78f, h * 0.22f)
        )

        // Lower-left soft depth bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(wp.glowB.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(w * 0.18f, h * 0.76f),
                radius = w * 0.62f
            ),
            radius = w * 0.62f,
            center = Offset(w * 0.18f, h * 0.76f)
        )

        // Center-top subtle twilight blend
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(wp.glowC.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(w * 0.42f, h * 0.12f),
                radius = w * 0.55f
            ),
            radius = w * 0.55f,
            center = Offset(w * 0.42f, h * 0.12f)
        )
    }
}
