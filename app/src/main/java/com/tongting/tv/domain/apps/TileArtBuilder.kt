package com.tongting.tv.domain.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable

data class MorandiTileArt(
    val iconBitmap: Bitmap?,
    val gradientTopColor: Int,
    val gradientBottomColor: Int
)

/**
 * Morandi Matte Tile asset builder:
 * - Renders every app's icon to a crisp uniform 160x160 bitmap.
 * - Extracts a calm, low-saturation Morandi matte gradient pair (top -> bottom)
 *   preserving brand hue while eliminating harsh neon or blinding white blocks.
 */
object TileArtBuilder {
    const val ICON_SIZE = 160

    fun buildMorandiTileArt(
        packageName: String,
        iconDrawable: Drawable?
    ): MorandiTileArt {
        val iconBmp = iconDrawable?.let { renderDrawableSquare(it, ICON_SIZE) }
        val (top, bottom) = if (iconBmp != null) {
            val sample = 64
            val scaled = Bitmap.createScaledBitmap(iconBmp, sample, sample, true)
            val pixels = IntArray(sample * sample)
            scaled.getPixels(pixels, 0, sample, 0, 0, sample, sample)
            if (scaled !== iconBmp) scaled.recycle()
            TileColorExtractor.extractGradientPair(pixels, sample, sample, packageName)
        } else {
            TileColorExtractor.fallbackFor(packageName)
        }
        return MorandiTileArt(
            iconBitmap = iconBmp,
            gradientTopColor = top,
            gradientBottomColor = bottom
        )
    }

    private fun renderDrawableSquare(drawable: Drawable, size: Int): Bitmap? {
        return runCatching {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(c)
            bmp
        }.getOrNull()
    }
}
