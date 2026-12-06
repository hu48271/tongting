package com.tongting.tv

import com.tongting.tv.domain.apps.TileColorExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileColorExtractorTest {

    @Test
    fun normalizesVibrantBrandColorIntoMutedMorandiGradient() {
        // 8x8 icon with vivid Bilibili coral pink
        val pink = 0xFFFB7299.toInt()
        val pixels = IntArray(64) { pink }
        val (top, bottom) = TileColorExtractor.extractGradientPair(pixels, 8, 8, "com.bilibili.tv")

        assertNotEquals(top, bottom)
        val (_, topS, topL) = TileColorExtractor.rgbToHsl(
            (top ushr 16) and 0xFF,
            (top ushr 8) and 0xFF,
            top and 0xFF
        )
        val (_, botS, botL) = TileColorExtractor.rgbToHsl(
            (bottom ushr 16) and 0xFF,
            (bottom ushr 8) and 0xFF,
            bottom and 0xFF
        )
        // Must stay strictly in deep smoked Morandi saturation & lightness bounds for TV panels
        assertTrue("Expected deep muted saturation <= 0.17, got $topS", topS in 0.07f..0.17f)
        assertTrue("Expected deep muted bottom saturation <= 0.16, got $botS", botS in 0.06f..0.16f)
        assertTrue("Expected calm dark-matte top lightness, got $topL", topL in 0.23f..0.32f)
        assertTrue("Expected deeper bottom lightness than top", botL < topL)
    }

    @Test
    fun avoidsBlindingWhiteTilesAndMapsToCalmMorandiFallback() {
        val white = 0xFFFFFFFF.toInt()
        val pixels = IntArray(64) { white }
        val (top, bottom) = TileColorExtractor.extractGradientPair(pixels, 8, 8, "com.netflix.ninja")

        val (_, _, topL) = TileColorExtractor.rgbToHsl(
            (top ushr 16) and 0xFF,
            (top ushr 8) and 0xFF,
            top and 0xFF
        )
        assertTrue("White icons must not produce blinding white tiles, got L=$topL", topL < 0.60f)
        assertNotEquals(top, bottom)
    }

    @Test
    fun fallsBackDeterministicallyForEmptyOrTransparentIcons() {
        val transparent = IntArray(16) { 0x00000000 }
        val first = TileColorExtractor.extractGradientPair(transparent, 4, 4, "com.sample.app")
        val second = TileColorExtractor.extractGradientPair(transparent, 4, 4, "com.sample.app")
        assertEquals(first, second)
    }
}
